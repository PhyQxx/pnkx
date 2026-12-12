package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.*;
import com.pnkx.ai.domain.po.PxAiModelConfig;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.web.service.intent.*;
import com.pnkx.web.controller.life.AiFeatureConfigController;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PNKX_TEST_MYSQL_URL",matches="jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AiFeatureConfigIntegrationTest {
    JdbcTemplate db;DriverManagerDataSource ds;AiFeatureConfigService features;PxAiModelConfigMapper models;
    MockEnvironment env;
    @BeforeEach void setup() {
        ds=new DriverManagerDataSource(System.getenv("PNKX_TEST_MYSQL_URL"),"root","pnkx_local_test_only");db=new JdbcTemplate(ds);
        db.execute("drop table if exists sys_config");db.execute("drop table if exists sys_menu");
        db.execute("create table sys_config(config_id bigint auto_increment primary key,config_name varchar(100),config_key varchar(100),config_value longtext,config_type char(1),create_by varchar(64),create_time datetime,update_by varchar(64),update_time datetime,remark varchar(500)) engine=InnoDB");
        db.execute("create table sys_menu(menu_id bigint primary key,menu_name varchar(50),component varchar(200),path varchar(200)) engine=InnoDB");
        db.update("insert into sys_menu values(100,'AI模型配置','px/life/aiModel/index','aiModel')");migrate();
        env=new MockEnvironment().withProperty("ai.agent.read-only.enabled","true").withProperty("ai.agent.planning.enabled","true")
                .withProperty("ai.agent.conversation.enabled","true").withProperty("ai.agent.supply-query.enabled","true")
                .withProperty("ai.agent.read-only.user-ids","7").withProperty("ai.agent.read-only.model-ids","1");
        models=mock(PxAiModelConfigMapper.class);var model=new PxAiModelConfig();model.setId(1L);model.setIsEnabled("1");
        when(models.selectPxAiModelConfigById(1L)).thenReturn(model);
        features=instance();SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(1));
    }
    void migrate(){new ResourceDatabasePopulator(new FileSystemResource("src/main/resources/db/migration/V1.9.16__ai_feature_config.sql")).execute(ds);}
    AiFeatureConfigService instance(){return new AiFeatureConfigService(db,new DataSourceTransactionManager(ds),env,models);}
    JSONObject body(){return JSON.parseObject(JSON.toJSONString(features.current()));}
    AiRequestContext context(String id){return AiRequestContext.create("7","session",id,false,java.time.Duration.ofSeconds(20));}
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();AiClient.clearRequestContext();}

    @Test void migrationPreservesIdentityBindingsAndPreviousSettings() {
        assertEquals("AI配置",db.queryForObject("select menu_name from sys_menu where menu_id=100",String.class));
        assertEquals("aiModel",db.queryForObject("select path from sys_menu where menu_id=100",String.class));
        var input=body();input.put("supplyQueriesEnabled",false);features.save(input);migrate();
        assertFalse(features.current().supplyQueriesEnabled());assertEquals(1,db.queryForObject("select count(*) from sys_config",Integer.class));
    }
    @Test void savedSettingsReachAnotherInstanceButActiveRequestKeepsItsSnapshot() {
        var old=context("old");assertTrue(features.forRequest(old).supplyQueriesEnabled());
        var input=body();input.put("supplyQueriesEnabled",false);input.put("maxToolCalls",3);
        assertEquals(1,features.save(input).revision());assertTrue(features.forRequest(old).supplyQueriesEnabled());
        assertFalse(features.forRequest(context("new")).supplyQueriesEnabled());assertFalse(instance().current().supplyQueriesEnabled());
        assertEquals(8,features.forRequest(old).maxToolCalls());assertEquals(3,instance().current().maxToolCalls());
        var reads=new LifeReadTools(null,null,null,null);
        ReflectionTestUtils.setField(reads,"supplyQueries",new com.pnkx.life.service.LifeSupplyQueryService(db));ReflectionTestUtils.setField(reads,"features",features);
        assertEquals(8,reads.forRequest(LifeAssistantAgentTest.auth(7),old,8).size());
        assertEquals(4,reads.forRequest(LifeAssistantAgentTest.auth(7),context("new-tools"),8).size());
    }
    @Test void plannerRegistryAndConversationFlagsFollowNewRequests() {
        var client=mock(AiClient.class);var seq=new AtomicInteger();when(client.context()).thenAnswer(call->context("registry"+seq.incrementAndGet()));
        var runtime=new LifeAssistantAgent(client,new LifeReadTools(null,null,null,null));ReflectionTestUtils.setField(runtime,"features",features);
        var planner=new AgentPlanHandler(runtime,client,mock(com.pnkx.life.service.IPxAiOperationLogService.class));var registry=new AiToolRegistry(List.of(planner));
        assertNotNull(registry.get("operation_plan"));var input=body();input.put("planningEnabled",false);input.put("conversationEnabled",false);features.save(input);
        assertNull(registry.get("operation_plan"));assertTrue(registry.descriptors().isEmpty());
        var conversations=new AgentConversationService(db,new DataSourceTransactionManager(ds),new AgentContextCompactor());ReflectionTestUtils.setField(conversations,"features",features);
        assertFalse(conversations.enabled(context("disabled")));
        input=body();input.put("planningEnabled",true);features.save(input);assertNotNull(registry.get("operation_plan"));
    }
    @Test void ordinaryUsersCannotReadOrChangeGlobalConfiguration() {
        SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(7));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->new AiFeatureConfigController(features).get());
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->features.save(body()));
        assertEquals("{}",db.queryForObject("select config_value from sys_config",String.class));
    }
    @Test void validationAndStaleRevisionDoNotOverwriteCommittedSettings() {
        var stale=body();var change=body();change.put("readOnlyEnabled",false);features.save(change);
        assertThrows(ServiceException.class,()->features.save(stale));assertFalse(features.current().readOnlyEnabled());
        var invalid=body();invalid.put("maxIters",100);assertThrows(ServiceException.class,()->features.save(invalid));
        var missing=body();missing.put("readOnlyEnabled",true);missing.put("modelIds","999");assertThrows(ServiceException.class,()->features.save(missing));
        assertEquals(1,features.current().revision());
    }
    @Test void concurrentAdminEditsCommitOneCompleteVersion() throws Exception {
        var a=body();var b=body();a.put("maxToolCalls",3);b.put("maxToolCalls",5);var pool=Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results=new ArrayList<>();for(var input:List.of(a,b))results.add(pool.submit(()->{
                SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(1));
                try{features.save(input);return true;}catch(ServiceException conflict){return false;}finally{SecurityContextHolder.clearContext();}
            }));
            assertNotEquals(results.get(0).get(5,TimeUnit.SECONDS),results.get(1).get(5,TimeUnit.SECONDS));
            assertEquals(1,features.current().revision());assertTrue(Set.of(3,5).contains(features.current().maxToolCalls()));
        }finally{pool.shutdownNow();}
    }
    @Test void invalidSystemParameterFailsClosedRatherThanEnablingDefaults() {
        db.update("update sys_config set config_value=?","{\"supplyQueriesEnabled\":\"false\"}");
        assertThrows(ServiceException.class,()->features.forRequest(context("bad")));
    }
    @Test void genericSystemParameterEndpointsCannotBypassFeatureValidation() {
        var controller=new com.pnkx.web.controller.system.SysConfigController();
        var configs=mock(com.pnkx.system.service.ISysConfigService.class);ReflectionTestUtils.setField(controller,"configService",configs);
        var stored=new com.pnkx.system.domain.SysConfig();stored.setConfigId(10L);stored.setConfigKey(AiFeatureConfigService.KEY);
        when(configs.selectConfigById(10L)).thenReturn(stored);
        SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(7));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->controller.add(stored));
        var alternate=new com.pnkx.system.domain.SysConfig();alternate.setConfigKey("AI.AGENT.FEATURES ");
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->controller.add(alternate));
        var rename=new com.pnkx.system.domain.SysConfig();rename.setConfigId(10L);rename.setConfigKey("innocent");
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->controller.edit(rename));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->controller.remove(new Long[]{10L}));
        verify(configs,never()).updateConfig(any());verify(configs,never()).deleteConfigByIds(any());
        SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(1));
        assertThrows(ServiceException.class,()->controller.add(stored));
    }
    @Test void addingOptionalFeaturesPreservesSavedValuesAndFutureFields() {
        db.update("update sys_config set config_value=?","{\"supplyQueriesEnabled\":false,\"futureFlag\":true}");
        assertFalse(features.current().supplyQueriesEnabled());var input=body();features.save(input);
        var stored=JSON.parseObject(db.queryForObject("select config_value from sys_config",String.class));
        assertTrue(stored.getBooleanValue("futureFlag"));assertFalse(stored.getBooleanValue("supplyQueriesEnabled"));
        input=body();input.put("unexpectedWriterField",true);var invalid=input;assertThrows(ServiceException.class,()->features.save(invalid));
    }
    @Test void supplyDraftSwitchInheritsDefaultThenChangesOnlyForNewRequests() {
        env.setProperty("ai.agent.supply-planning.enabled","true");
        db.update("update sys_config set config_value=?","{\"financeQueriesEnabled\":false}");
        var previous=context("supply-before");assertTrue(features.forRequest(previous).supplyPlanningEnabled());
        var input=body();input.put("supplyPlanningEnabled",false);features.save(input);
        assertTrue(features.forRequest(previous).supplyPlanningEnabled());
        assertFalse(features.forRequest(context("supply-after")).supplyPlanningEnabled());assertFalse(features.current().financeQueriesEnabled());
    }
}

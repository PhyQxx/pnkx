package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.mapper.PxRecipeMapper;
import com.pnkx.life.service.*;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import com.pnkx.web.service.operation.OperationPlanService;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PNKX_TEST_MYSQL_URL",matches="jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentPlanIntegrationTest {
    JdbcTemplate db;
    AgentPlanService service;
    OperationPlanService plans;
    @BeforeEach void setup() throws Exception {
        var ds=new DriverManagerDataSource(System.getenv("PNKX_TEST_MYSQL_URL"),"root","pnkx_local_test_only");
        db=new JdbcTemplate(ds);
        for(String name:List.of("px_ai_plan_context","px_operation_step","px_operation_plan","px_ai_plan_dependency","test_agent_todo"))db.execute("drop table if exists "+name);
        for(String file:List.of("V1.6.8__operation_plans.sql","V1.7.0__operation_recovery.sql",
                "V1.8.2__operation_plan_replacements.sql","V1.9.14__ai_plan_sessions.sql",
                "V1.9.23__ai_plan_dependency.sql")) {
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                    new org.springframework.core.io.FileSystemResource("src/main/resources/db/migration/"+file)).execute(ds);
        }
        db.execute("create table test_agent_todo(id bigint auto_increment primary key,client_uuid varchar(100) unique,content varchar(2000),owner_id varchar(64)) engine=InnoDB");
        IPxToDoService todos=mock(IPxToDoService.class);
        when(todos.insertPxToDo(any())).thenAnswer(call->{
            PxToDo todo=call.getArgument(0);
            db.update("insert into test_agent_todo(client_uuid,content,owner_id) values(?,?,?)",todo.getClientUuid(),todo.getContent(),todo.getCreateBy());
            todo.setId(db.queryForObject("select id from test_agent_todo where client_uuid=?",Long.class,todo.getClientUuid()));return 1;
        });
        var manager=new DataSourceTransactionManager(ds);
        plans=new OperationPlanService(db,manager,todos,mock(IPxMealPlanService.class),mock(PxRecipeMapper.class),
                mock(ShoppingWorkflowService.class),mock(DataPermissionService.class));
        service=new AgentPlanService(db,plans,manager);
    }
    AiRequestContext context(String user,String session,String request) {
        return AiRequestContext.create(user,session,request,false,Duration.ofSeconds(20));
    }
    JSONObject body(String... contents) {
        JSONArray steps=new JSONArray();for(String content:contents)steps.add(new JSONObject().fluentPut("toolCode","todo.create")
                .fluentPut("input",new JSONObject().fluentPut("content",content)));
        return new JSONObject().fluentPut("title","测试草稿").fluentPut("steps",steps);
    }
    JSONObject confirm(String session,long revision) {return new JSONObject().fluentPut("sessionId",session).fluentPut("expectedRevision",revision);}
    long written() {return db.queryForObject("select count(*) from test_agent_todo",Long.class);}

    @Test void draftAndRevisionNeverWriteBusinessDataAndOldConfirmationCannotExecuteReplacement() {
        JSONObject old=service.prepare(body("买菜","散步"),context("7","s1","r1"));
        assertEquals(0,written());
        JSONObject next=service.revise(old.getString("id"),0L,body("买水果","散步","读书"),context("7","s1","r2"));
        assertNotEquals(old.getString("id"),next.getString("id"));assertEquals(0,written());
        assertEquals("cancelled",service.confirm(old.getString("id"),confirm("s1",0),"7").getString("status"));
        assertEquals(0,written());
        assertEquals("succeeded",service.confirm(next.getString("id"),confirm("s1",0),"7").getString("status"));
        assertEquals(3,written());
        service.confirm(next.getString("id"),confirm("s1",0),"7");assertEquals(3,written());
    }

    @Test void wrongSessionOwnerMissingRevisionAndStaleVersionAreRejectedBeforeWrites() {
        var ctx=context("7","s1","r1");String id=service.prepare(body("a","b"),ctx).getString("id");
        assertThrows(Exception.class,()->service.confirm(id,confirm("s2",0),"7"));
        assertThrows(Exception.class,()->service.confirm(id,confirm("s1",0),"8"));
        assertThrows(Exception.class,()->service.confirm(id,new JSONObject().fluentPut("sessionId","s1"),"7"));
        assertThrows(Exception.class,()->service.confirm(id,confirm("s1",9),"7"));
        assertThrows(Exception.class,()->service.revise(id,9L,body("changed"),context("7","s1","r2")));
        assertEquals(0,written());assertEquals("awaiting_confirmation",plans.get(id,"7").getString("status"));
        assertThrows(Exception.class,()->service.getForSession(id,context("7","s2","r3")));
    }

    @Test void failedReplacementRollsBackAndSameRequestRetryReusesOriginal() {
        var ctx=context("7","s1","r1");String id=service.prepare(body("a","b"),ctx).getString("id");
        assertEquals(id,service.prepare(body("a","b"),ctx).getString("id"));
        assertThrows(Exception.class,()->service.prepare(body("other"),ctx));
        var bad=body("x");bad.getJSONArray("steps").getJSONObject(0).getJSONObject("input").put("dueDate","bad-date");
        assertThrows(Exception.class,()->service.revise(id,0L,bad,context("7","s1","r2")));
        assertEquals("awaiting_confirmation",plans.get(id,"7").getString("status"));
        assertEquals(1,db.queryForObject("select count(*) from px_operation_plan",Integer.class));
        assertEquals(1,db.queryForObject("select count(*) from px_ai_plan_context",Integer.class));
    }

    @Test void concurrentPrepareAndConfirmAreIdempotent() throws Exception {
        var ctx=context("7","s1","r1");var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->service.prepare(body("a","b"),ctx));var b=pool.submit(()->service.prepare(body("a","b"),ctx));
            String id=a.get(10,TimeUnit.SECONDS).getString("id");assertEquals(id,b.get(10,TimeUnit.SECONDS).getString("id"));
            assertEquals(1,db.queryForObject("select count(*) from px_operation_plan",Integer.class));
            var c=pool.submit(()->service.confirm(id,confirm("s1",0),"7"));
            var d=pool.submit(()->service.confirm(id,confirm("s1",0),"7"));c.get(10,TimeUnit.SECONDS);d.get(10,TimeUnit.SECONDS);
            assertEquals(2,written());
        } finally {pool.shutdownNow();}
    }

    @Test void sameUserDifferentSessionsKeepIndependentDraftsAndCannotCancelEachOther() {
        String a=service.prepare(body("a"),context("7","s1","r1")).getString("id");
        String b=service.prepare(body("b"),context("7","s2","r1")).getString("id");assertNotEquals(a,b);
        assertThrows(Exception.class,()->service.cancel(a,confirm("s2",0),"7"));
        service.cancel(a,confirm("s1",0),"7");assertEquals("awaiting_confirmation",plans.get(b,"7").getString("status"));
        assertEquals(0,written());
    }

    @Test void modelCannotInjectOwnershipFieldsOrUnsupportedMutations() {
        var injected=body("a");injected.getJSONArray("steps").getJSONObject(0).getJSONObject("input").put("createBy","8");
        assertThrows(Exception.class,()->service.prepare(injected,context("7","s1","r1")));
        var deleted=body("a");deleted.getJSONArray("steps").getJSONObject(0).put("toolCode","todo.delete");
        assertThrows(Exception.class,()->service.prepare(deleted,context("7","s1","r2")));
        assertEquals(0,db.queryForObject("select count(*) from px_operation_plan",Integer.class));
    }
    @Test void committedBusinessResultIsNotReportedAsFailureWhenAuditIsUnavailable() {
        String id=service.prepare(body("a"),context("7","s1","r1")).getString("id");
        var logs=mock(IPxAiOperationLogService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"operationLogs",logs);
        doThrow(new IllegalStateException("audit unavailable")).when(logs).finishWriteDetail(any(),any(),any(),any(),any(),any());
        assertEquals("succeeded",service.confirm(id,confirm("s1",0),"7").getString("status"));
        assertEquals(1,written());
        verify(logs).finishWriteDetail(eq("r1"),eq("confirmed"),anyString(),anyString(),isNull(),isNull());
    }

}

package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.*;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.pnkx.web.service.agent.LifeAssistantAgentTest.*;

@EnabledIfEnvironmentVariable(named="PNKX_TEST_MYSQL_URL",matches="jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentFinanceIntegrationTest {
    JdbcTemplate db;DriverManagerDataSource ds;LifeFinanceQueryService service;LifeReadTools reads;
    @BeforeEach void setup() {
        ds=new DriverManagerDataSource(System.getenv("PNKX_TEST_MYSQL_URL"),"root","pnkx_local_test_only");db=new JdbcTemplate(ds);
        for(String table:List.of("px_bookkeeping_record","px_bookkeeping_classification","px_bookkeeping_account"))db.execute("drop table if exists "+table);
        db.execute("create table px_bookkeeping_classification(id bigint primary key,type_name varchar(100),type_difference char(1),type_level char(1),type_parent_id bigint,order_num int default 0,create_by varchar(64),del_flag int default 0)");
        db.execute("create table px_bookkeeping_account(id bigint primary key,account_name varchar(100),create_by varchar(64),del_flag int default 0,remark varchar(255))");
        db.execute("create table px_bookkeeping_record(id bigint auto_increment primary key,type bigint,account bigint,other_account bigint,pay_time datetime,money decimal(18,2),remark varchar(255),images varchar(255),create_by varchar(64),del_flag int default 0)");
        db.update("insert into px_bookkeeping_classification(id,type_name,type_difference,type_level,type_parent_id,create_by,del_flag) values(100,'支出','1','0',0,'7',0),(101,'餐饮','1','1',100,'7',0),(102,'工资','0','1',0,'7',0),(103,'失效分类','1','1',100,'7',1),(201,'other-private-category','1','1',0,'8',0)");
        db.update("insert into px_bookkeeping_account(id,account_name,create_by,del_flag,remark) values(1,'本人账户','7',0,'private-account-remark'),(2,'other-private-account','8',0,''),(3,'失效账户','7',1,'')");
        service=new LifeFinanceQueryService(db);
        reads=new LifeReadTools(mock(GlobalSearchService.class),mock(IPxBookkeepingBudgetService.class),mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
        ReflectionTestUtils.setField(reads,"financeQueries",service);SecurityContextHolder.getContext().setAuthentication(auth(7));
    }
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
    JSONObject json(Object value){return JSON.parseObject(JSON.toJSONString(value));}
    Map<String,Object> query(){return new HashMap<>(Map.of("startDate","2026-12-01","endDate","2026-12-09","direction","all","categoryId","","accountId","","keyword","","page",1,"pageSize",2));}
    long add(String owner,long type,long account,String amount,String time,String remark,int deleted){
        db.update("insert into px_bookkeeping_record(create_by,type,account,money,pay_time,remark,images,del_flag) values(?,?,?,?,?,?,?,?)",owner,type,account,amount,time,remark,"private-photo",deleted);
        return db.queryForObject("select max(id) from px_bookkeeping_record",Long.class);
    }
    @Test void exactSummaryCoversAllRowsWhileDetailsArePagedAndTransfersExcluded() {
        add("7",101,1,"0.10","2026-12-09 00:00:00","早餐",0);add("7",101,1,"0.20","2026-12-09 23:59:59","晚餐",0);
        add("7",102,1,"1000.01","2026-12-02 00:00:00","工资",0);add("7",0,1,"9999.99","2026-12-03 00:00:00","转账",0);
        add("7",101,1,"500.00","2026-12-10 00:00:00","范围外",0);add("8",201,2,"100.00","2026-12-09 00:00:00","他人",0);
        add("7",101,1,"800.00","2026-12-01 00:00:00","已删除",1);
        var result=json(service.query(query()));assertEquals("0.30",result.getString("expense"));assertEquals("1000.01",result.getString("income"));
        assertEquals(4,result.getIntValue("recordCount"));assertEquals(1,result.getIntValue("transferCount"));
        assertEquals("9999.99",result.getString("transferAmount"));
        assertTrue(result.getBooleanValue("totalsComplete"));assertTrue(result.getBooleanValue("hasMore"));assertEquals(2,result.getJSONArray("items").size());
        assertEquals("2026-12-09 23:59:59",result.getJSONArray("items").getJSONObject(0).getString("payTime"));
        assertFalse(result.toJSONString().contains("private-photo"));assertFalse(result.toJSONString().contains("早餐"));
        var second=query();second.put("page",2);assertEquals("0.30",json(service.query(second)).getString("expense"));
    }
    @Test void keywordAndOwnedAccountCategoryFiltersPrecedeLimitAndNeverExpandForeignReferences() {
        for(int i=0;i<24;i++)add("7",101,1,"1.00","2026-12-08 00:00:00","普通记录",0);
        long match=add("7",101,1,"12.34","2026-12-01 00:00:00","目标关键词",0);
        add("7",201,2,"888.00","2026-12-02 00:00:00","不可展开引用",0);
        var input=query();input.put("keyword","目标关键词");input.put("categoryId","101");input.put("accountId","1");
        var result=json(service.query(input));assertEquals(1,result.getJSONArray("items").size());assertEquals(Long.toString(match),result.getJSONArray("items").getJSONObject(0).getString("id"));
        input=query();input.put("categoryId","201");assertTrue(json(service.query(input)).getJSONArray("items").isEmpty());
        result=json(service.query(query()));assertEquals(1,result.getIntValue("unclassifiedCount"));assertFalse(result.toJSONString().contains("other-private"));
        assertEquals("36.34",result.getString("expense"));
        assertEquals("36.34",result.getJSONArray("categories").stream().map(x->(JSONObject)x).filter(x->"101".equals(x.getString("categoryId"))).findFirst().orElseThrow().getString("amount"));
    }
    @Test void optionsExposeOnlyOwnedActiveCandidatesAndNeverBalancesOrStatistics() {
        var categories=json(service.options(Map.of("kind","categories","keyword","","direction","expense","page",1,"pageSize",20)));
        assertEquals(1,categories.getJSONArray("items").size());assertEquals("101",categories.getJSONArray("items").getJSONObject(0).getString("id"));
        var accounts=json(service.options(Map.of("kind","accounts","keyword","","direction","all","page",1,"pageSize",20)));
        assertEquals(Set.of("id","name"),accounts.getJSONArray("items").getJSONObject(0).keySet());assertFalse(accounts.toJSONString().contains("private-account-remark"));
    }
    @Test void duplicateDetectionUsesShanghaiDayAndNeverReturnsRawTransactionReferences() {
        add("7",101,1,"8.88","2026-12-09 00:00:00","单号:SECRET123",0);add("7",101,1,"8.88","2026-12-09 23:59:59","消费",0);
        add("7",101,1,"9.99","2026-12-01 10:00:00","交易号:UNIQUE456",0);add("7",101,1,"10.00","2026-12-02 10:00:00","订单号 UNIQUE456",0);
        add("8",201,2,"8.88","2026-12-09 00:00:00","SECRET123",0);add("7",0,1,"8.88","2026-12-09 00:00:00","转账",0);
        var result=json(service.duplicates(Map.of("startDate","2026-12-01","endDate","2026-12-09","keyword","")));
        assertEquals(4,result.getIntValue("scannedCount"));assertEquals(2,result.getJSONArray("groups").size());
        assertFalse(result.toJSONString().contains("SECRET123"));assertFalse(result.toJSONString().contains("UNIQUE456"));
        assertEquals(6,db.queryForObject("select count(*) from px_bookkeeping_record",Integer.class));
    }
    @Test void explicitDuplicateTimezoneDoesNotFollowJvmDefault() {
        var a=new com.pnkx.life.domain.po.PxBookkeepingRecord();a.setId(1L);a.setMoney(java.math.BigDecimal.ONE);
        a.setPayTime(Date.from(java.time.Instant.parse("2026-12-08T16:01:00Z")));
        var b=new com.pnkx.life.domain.po.PxBookkeepingRecord();b.setId(2L);b.setMoney(java.math.BigDecimal.ONE);
        b.setPayTime(Date.from(java.time.Instant.parse("2026-12-09T15:59:00Z")));
        assertEquals(1,com.pnkx.life.service.impl.BookkeepingDuplicates.group(List.of(a,b),java.time.ZoneId.of("Asia/Shanghai")).size());
        assertTrue(com.pnkx.life.service.impl.BookkeepingDuplicates.group(List.of(a,b),java.time.ZoneId.of("UTC")).isEmpty());
    }
    @Test void duplicateScanAndLargeCategoryOutputDeclareTruncation() {
        db.batchUpdate("insert into px_bookkeeping_record(create_by,type,account,money,pay_time) values('7',101,1,1.00,'2026-12-09 00:00:00')",Collections.nCopies(1001,new Object[0]));
        var duplicates=json(service.duplicates(Map.of("startDate","2026-12-01","endDate","2026-12-09","keyword","")));
        assertEquals(1000,duplicates.getIntValue("scannedCount"));assertTrue(duplicates.getBooleanValue("scanTruncated"));
        assertTrue(duplicates.getJSONArray("groups").getJSONObject(0).getBooleanValue("recordsTruncated"));
        for(int i=0;i<22;i++){db.update("insert into px_bookkeeping_classification(id,type_name,type_difference,type_level,create_by) values(?,?,'1','1','7')",300+i,"类"+i);add("7",300+i,1,"0.01","2026-12-02 00:00:00","",0);}
        var summary=json(service.monthly("2026-12"));assertTrue(summary.getBooleanValue("categoriesTruncated"));assertEquals(20,summary.getJSONArray("categories").size());assertEquals("1001.22",summary.getString("expense"));
    }
    @Test void monthlySummaryDoesNotUseTheLegacy3000RecordSample() {
        db.batchUpdate("insert into px_bookkeeping_record(create_by,type,account,money,pay_time) values('7',101,1,0.01,'2026-12-09 00:00:00')",Collections.nCopies(3001,new Object[0]));
        var result=json(service.monthly("2026-12"));assertEquals(3001,result.getIntValue("recordCount"));assertEquals("30.01",result.getString("expense"));assertFalse(result.getBooleanValue("truncated"));
    }
    @Test void missingAmountsAndInactiveCategoriesAreReportedRatherThanGuessed() {
        add("7",101,1,null,"2026-12-09 00:00:00","缺少金额",0);add("7",103,1,"5.00","2026-12-09 00:00:00","已失效分类",0);
        var result=json(service.monthly("2026-12"));assertEquals("0.00",result.getString("expense"));
        assertEquals(2,result.getIntValue("unclassifiedCount"));assertEquals(1,result.getIntValue("missingAmountCount"));
        assertTrue(result.getBooleanValue("totalsComplete"));
    }
    @Test void malformedQueriesAndWriteIntentCannotReachMutationTools() {
        var invalid=query();invalid.put("startDate","2025-01-01");assertThrows(IllegalArgumentException.class,()->service.query(invalid));
        var badId=query();badId.put("accountId","1 or 1=1");assertThrows(IllegalArgumentException.class,()->service.query(badId));
        var runtime=new LifeAssistantAgent(mock(AiClient.class),reads);ReflectionTestUtils.setField(runtime,"enabled",true);ReflectionTestUtils.setField(runtime,"userIds","7");ReflectionTestUtils.setField(runtime,"modelIds","1");
        assertTrue(runtime.eligible(context("7"),1L,"bookkeeping_manage","duplicates"));assertFalse(runtime.eligible(context("7"),1L,"bookkeeping_manage","delete"));
        assertTrue(reads.forRequest(auth(7),context("7"),8).stream().allMatch(io.agentscope.core.tool.AgentTool::isReadOnly));
    }
    @Test void runtimeFinancialSwitchWorksForNewRequestsAndPreservesSavedLegacyFields() {
        db.execute("drop table if exists sys_config");db.execute("create table sys_config(config_id bigint primary key,config_key varchar(100),config_value longtext,update_by varchar(64),update_time datetime)");
        db.update("insert into sys_config values(1,'ai.agent.features','{\"supplyQueriesEnabled\":false}',null,null)");
        var env=new MockEnvironment().withProperty("ai.agent.finance-query.enabled","true");
        var settings=new AiFeatureConfigService(db,new DataSourceTransactionManager(ds),env,mock(PxAiModelConfigMapper.class));ReflectionTestUtils.setField(reads,"features",settings);
        var old=context("7");assertEquals(7,reads.forRequest(auth(7),old,8).size());
        SecurityContextHolder.getContext().setAuthentication(auth(1));var input=json(settings.current());input.put("financeQueriesEnabled",false);settings.save(input);
        assertFalse(settings.current().supplyQueriesEnabled());assertEquals(4,reads.forRequest(auth(7),context("7"),8).size());assertEquals(7,reads.forRequest(auth(7),old,8).size());
    }
    @Test void reactCombinesRealOptionsAndLedgerQueriesWithoutWritingRecords() throws Exception {
        add("7",101,1,"12.34","2026-12-09 12:00:00","private-ref",0);
        try(var endpoint=new com.pnkx.ai.AiClientProtocolTest.Endpoint()) {
            var calls=List.of(Map.of("index",0,"id","options","type","function","function",Map.of("name","bookkeeping_options","arguments",JSON.toJSONString(Map.of("kind","categories","keyword","餐饮","direction","expense","page",1,"pageSize",2)))),
                    Map.of("index",1,"id","bills","type","function","function",Map.of("name","bookkeeping_query","arguments",JSON.toJSONString(query()))));
            endpoint.responses.add(com.pnkx.ai.AiClientProtocolTest.delta(Map.of("role","assistant","tool_calls",calls),"tool_calls")+"data: [DONE]\n\n");
            endpoint.responses.add(com.pnkx.ai.AiClientProtocolTest.answer("根据本人账单与分类，支出12.34元；没有修改账单。"));
            String answer=new LifeAssistantAgent(com.pnkx.ai.AiClientProtocolTest.client(endpoint),reads).answer("规则",List.of(),"查本月餐饮",1L,context("7"),auth(7));assertTrue(answer.contains("12.34"));
            endpoint.requests.poll(1,TimeUnit.SECONDS);String messages=endpoint.requests.poll(1,TimeUnit.SECONDS).getJSONArray("messages").toJSONString();
            assertTrue(messages.contains("12.34"));assertFalse(messages.contains("private-ref"));assertEquals(1,db.queryForObject("select count(*) from px_bookkeeping_record",Integer.class));
        }
    }
    @Test void financeToolsShareBudgetRejectInjectedIdentityAndRestoreWorkerAuthentication() {
        add("7",101,1,"0.50","2026-12-09 00:00:00","private-own",0);add("8",201,2,"999.00","2026-12-09 00:00:00","private-other",0);
        var tools=reads.forRequest(auth(7),context("7"),1);
        var bills=tools.stream().filter(t->t.getName().equals("bookkeeping_query")).findFirst().orElseThrow();
        SecurityContextHolder.clearContext();var result=bills.callAsync(input(query())).block();
        assertNotEquals(io.agentscope.core.message.ToolResultState.ERROR,result.getState());
        var body=JSON.parseObject(((io.agentscope.core.message.TextBlock)result.getOutput().getFirst()).getText());assertEquals("0.50",body.getString("expense"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR,bills.callAsync(input(query())).block().getState());
        var injected=query();injected.put("userId","8");
        var fresh=reads.forRequest(auth(7),context("7"),8).stream().filter(t->t.getName().equals("bookkeeping_query")).findFirst().orElseThrow();
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR,fresh.callAsync(input(injected)).block().getState());
        assertEquals(2,db.queryForObject("select count(*) from px_bookkeeping_record",Integer.class));
    }
}

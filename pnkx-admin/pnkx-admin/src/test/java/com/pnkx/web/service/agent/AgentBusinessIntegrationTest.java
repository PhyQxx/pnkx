package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.*;
import com.pnkx.life.service.impl.*;
import com.pnkx.web.service.operation.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIfEnvironmentVariable(named="PNKX_TEST_MYSQL_URL",matches="jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentBusinessIntegrationTest {
    JdbcTemplate db;
    PxToDoServiceImpl queryService;
    IPxToDoService todos;
    AgentPlanService agent;
    OperationPlanService plans;
    SqlSessionTemplate session;
    @BeforeEach void setup() throws Exception {
        var ds=new DriverManagerDataSource(System.getenv("PNKX_TEST_MYSQL_URL"),"root","pnkx_local_test_only");
        db=new JdbcTemplate(ds);
        for(String table:List.of("px_ai_plan_context","px_operation_step","px_operation_plan","px_ai_plan_dependency","px_to_do"))db.execute("drop table if exists "+table);
        for(String file:List.of("V1.6.8__operation_plans.sql","V1.7.0__operation_recovery.sql","V1.8.2__operation_plan_replacements.sql","V1.9.14__ai_plan_sessions.sql","V1.9.23__ai_plan_dependency.sql"))
            new ResourceDatabasePopulator(new FileSystemResource("src/main/resources/db/migration/"+file)).execute(ds);
        db.execute("create table px_to_do(id bigint auto_increment primary key,content varchar(2000),performer varchar(64),plan_start_time varchar(32),plan_end_time varchar(32),status boolean default false,label varchar(100),version varchar(64),client_uuid varchar(100) unique,create_by varchar(64),create_time datetime,update_by varchar(64),update_time datetime,finish_by varchar(64),finish_time varchar(32),remark varchar(255),priority int,kanban_status int,parent_id bigint,sort_order int) engine=InnoDB");
        var factory=new SqlSessionFactoryBean();factory.setDataSource(ds);
        factory.setMapperLocations(new FileSystemResource("../pnkx-life/src/main/resources/mapper/PxToDoMapper.xml"));
        session=new SqlSessionTemplate(factory.getObject());
        var mapper=session.getMapper(PxToDoMapper.class);
        queryService=new PxToDoServiceImpl();ReflectionTestUtils.setField(queryService,"pxToDoMapper",mapper);
        todos=mock(IPxToDoService.class);
        when(todos.selectPxToDoById(anyLong())).thenAnswer(call->mapper.selectPxToDoById(call.getArgument(0)));
        when(todos.insertPxToDo(any())).thenAnswer(call->{PxToDo t=call.getArgument(0);return mapper.insertPxToDo(t);});
        when(todos.updatePxToDo(any())).thenAnswer(call->{PxToDo t=call.getArgument(0);return mapper.updatePxToDo(t);});
        when(todos.deletePxToDoById(anyLong())).thenAnswer(call->mapper.deletePxToDoById(call.getArgument(0)));
        var manager=new DataSourceTransactionManager(ds);
        plans=new OperationPlanService(db,manager,todos,mock(IPxMealPlanService.class),mock(PxRecipeMapper.class),mock(ShoppingWorkflowService.class),mock(DataPermissionService.class));
        var mutations=new TodoMutationTool(db,todos);ReflectionTestUtils.setField(plans,"todoMutations",mutations);
        agent=new AgentPlanService(db,plans,manager);ReflectionTestUtils.setField(agent,"todos",todos);ReflectionTestUtils.setField(agent,"todoMutations",mutations);
        SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(7));
    }
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
    AiRequestContext context(String request){return AiRequestContext.create("7","session",request,false,Duration.ofSeconds(20));}
    long add(String owner,String content,String date,boolean done,long parent) {
        db.update("insert into px_to_do(create_by,content,plan_start_time,status,parent_id) values(?,?,?,?,?)",owner,content,date,done,parent);
        return db.queryForObject("select max(id) from px_to_do",Long.class);
    }
    JSONObject mutate(String code,long id) {
        return new JSONObject().fluentPut("toolCode",code).fluentPut("input",new JSONObject().fluentPut("todoId",Long.toString(id))
                .fluentPut("expectedSnapshot",AgentBusinessQueries.snapshot(todos.selectPxToDoById(id))));
    }
    JSONObject plan(JSONObject... steps){return new JSONObject().fluentPut("title","待办测试").fluentPut("steps",new JSONArray(List.of(steps)));}
    JSONObject confirmation(){return new JSONObject().fluentPut("sessionId","session").fluentPut("expectedRevision",0);}
    JSONObject creation(){return new JSONObject().fluentPut("toolCode","todo.create").fluentPut("input",new JSONObject().fluentPut("content","准备事项"));}

    @Test void sqlFiltersBeforeLimitIncludesSubtasksAndDoesNotExposeAnotherOwner() {
        for(int i=0;i<25;i++)add("7","其他事项","2026-12-02",false,0);
        long a=add("7","买菜A","2026-12-07 23:59:59",false,0);
        long b=add("7","买菜B","2026-12-02",false,99);
        long c=add("7","买菜C","2026-12-01",false,0);
        add("8","买菜-private","2026-12-01",false,0);add("7","买菜-done","2026-12-02",true,0);
        add("7","买菜-nextday","2026-12-08",false,0);add("7","买菜-unscheduled",null,false,0);
        var first=queryService.selectAiPage("买菜",false,LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-07"),1,2);
        assertEquals(List.of(c,b,a),first.stream().map(PxToDo::getId).toList());
        assertEquals(List.of(a),queryService.selectAiPage("买菜",false,LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-07"),2,2).stream().map(PxToDo::getId).toList());
        assertThrows(Exception.class,()->queryService.selectAiPage("",null,null,null,0,2));
        assertThrows(Exception.class,()->queryService.selectAiPage("",null,LocalDate.parse("2026-01-01"),LocalDate.parse("2026-12-01"),1,2));
    }

    @Test void modifyAndCreateWaitForConfirmationAndRepeatedConfirmationDoesNotRepeatWrites() {
        long id=add("7","原内容","2026-12-10",false,0);
        var update=mutate("todo.update",id);update.getJSONObject("input").put("newContent","新内容");
        var draft=agent.prepare(plan(update,creation()),context("r1"));String planId=draft.getString("id");
        assertEquals("原内容",todos.selectPxToDoById(id).getContent());assertEquals(1,db.queryForObject("select count(*) from px_to_do",Integer.class));
        var input=JSON.parseObject(draft.getJSONArray("steps").getJSONObject(0).getString("input_json"));
        assertTrue(input.containsKey("targetHashes"));assertFalse(input.containsKey("expectedSnapshot"));assertFalse(input.containsKey("todoId"));
        assertEquals("2026-12-10",input.getJSONArray("targets").getJSONObject(0).getString("planStartTime"));
        assertEquals("succeeded",agent.confirm(planId,confirmation(),"7").getString("status"));
        assertEquals("新内容",todos.selectPxToDoById(id).getContent());assertEquals(2,db.queryForObject("select count(*) from px_to_do",Integer.class));
        agent.confirm(planId,confirmation(),"7");verify(todos,times(1)).updatePxToDo(any());verify(todos,times(1)).insertPxToDo(any());
    }

    @Test void staleQueryAndForeignOwnerAreRejectedBeforePreviewAndStalePreviewCannotWrite() {
        long id=add("7","原内容",null,false,0);var stale=mutate("todo.complete",id);
        db.update("update px_to_do set content='新版本' where id=?",id);
        assertThrows(Exception.class,()->agent.prepare(plan(stale),context("r1")));
        long foreign=add("8","私人",null,false,0);
        assertThrows(Exception.class,()->agent.prepare(plan(mutate("todo.delete",foreign)),context("r2")));
        assertEquals(0,db.queryForObject("select count(*) from px_operation_plan",Integer.class));
        var draft=agent.prepare(plan(mutate("todo.complete",id)),context("r3"));
        db.update("update px_to_do set label='并发修改' where id=?",id);
        assertEquals("failed",agent.confirm(draft.getString("id"),confirmation(),"7").getString("status"));
        assertFalse(todos.selectPxToDoById(id).getStatus());verify(todos,never()).updatePxToDo(any());
    }

    @Test void completedAndDeletedPlansAreIndependentlyConfirmed() {
        long a=add("7","完成我",null,false,0),b=add("7","删除我",null,false,0);
        var complete=agent.prepare(plan(mutate("todo.complete",a)),context("complete"));
        var deletion=agent.prepare(plan(mutate("todo.delete",b)),context("delete"));
        assertNotNull(todos.selectPxToDoById(b));assertFalse(todos.selectPxToDoById(a).getStatus());
        assertEquals("succeeded",agent.confirm(complete.getString("id"),confirmation(),"7").getString("status"));
        assertTrue(todos.selectPxToDoById(a).getStatus());assertNotNull(todos.selectPxToDoById(b));
        assertEquals("succeeded",agent.confirm(deletion.getString("id"),confirmation(),"7").getString("status"));
        assertNull(todos.selectPxToDoById(b));
    }

    @Test void reactQueriesRealMysqlThenPreparesMixedPlanWithoutWritingBusinessData() throws Exception {
        long id=add("7","原内容","2026-12-10",false,0);
        var mutation=mutate("todo.update",id);mutation.getJSONObject("input").put("planStartTime","2026-12-12");
        JSONObject body=plan(mutation,creation());
        try(var endpoint=new com.pnkx.ai.AiClientProtocolTest.Endpoint()) {
            endpoint.responses.add(toolResponse("q1","todo_query",new JSONObject().fluentPut("keyword","原内容").fluentPut("status","open")
                    .fluentPut("startDate","").fluentPut("endDate","").fluentPut("page",1).fluentPut("pageSize",5)));
            endpoint.responses.add(toolResponse("p1","prepare_operation_plan",body));
            endpoint.responses.add(com.pnkx.ai.AiClientProtocolTest.answer("已准备两步草稿，请确认，尚未执行。"));
            var reads=new LifeReadTools(mock(com.pnkx.web.service.search.GlobalSearchService.class),mock(IPxBookkeepingBudgetService.class),
                    mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
            ReflectionTestUtils.setField(reads,"businessQueries",new AgentBusinessQueries(queryService,mock(IPxNoteService.class),mock(IPxDiaryService.class),plans));
            var runtime=new LifeAssistantAgent(com.pnkx.ai.AiClientProtocolTest.client(endpoint),reads);
            ReflectionTestUtils.setField(runtime,"planTools",new AgentPlanTools(agent));
            var progress=new java.io.ByteArrayOutputStream();
            var reply=runtime.plan("规则",List.of(),"查待办，把它改到周六再创建准备事项",1L,context("react"),LifeAssistantAgentTest.auth(7),null,new AgentToolProgress(progress));
            assertNotNull(reply.plan());assertEquals(2,reply.plan().getJSONArray("steps").size());
            assertEquals("awaiting_confirmation",reply.plan().getString("status"));
            assertEquals("2026-12-10",todos.selectPxToDoById(id).getPlanStartTime());
            assertEquals(1,db.queryForObject("select count(*) from px_to_do",Integer.class));
            assertTrue(progress.toString().contains("查询待办"));
            var first=endpoint.requests.poll(1,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(9,first.getJSONArray("tools").size());
            assertTrue(first.getJSONArray("tools").stream().map(JSON::toJSONString).noneMatch(value->value.contains("\"name\":\"execute")||value.contains("\"name\":\"confirm")));
        }
    }

    private String toolResponse(String id,String name,JSONObject args) {
        return com.pnkx.ai.AiClientProtocolTest.delta(Map.of("role","assistant","tool_calls",List.of(Map.of("index",0,"id",id,"type","function",
                "function",Map.of("name",name,"arguments",args.toJSONString())))),"tool_calls")+"data: [DONE]\n\n";
    }
}

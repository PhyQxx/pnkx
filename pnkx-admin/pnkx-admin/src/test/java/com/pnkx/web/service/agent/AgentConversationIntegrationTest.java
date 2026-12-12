package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.*;
import com.pnkx.ai.AiClientProtocolTest.Endpoint;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import com.pnkx.web.service.operation.AiChatHistoryService;
import io.agentscope.core.message.*;
import io.agentscope.core.model.*;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.util.JsonUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.FileSystemResource;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static com.pnkx.ai.AiClientProtocolTest.*;
import static com.pnkx.web.service.agent.LifeAssistantAgentTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PNKX_TEST_MYSQL_URL",matches="jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentConversationIntegrationTest {
    JdbcTemplate db;
    DataSourceTransactionManager manager;
    AgentContextCompactor compactor;
    AgentConversationService service;
    AiChatHistoryService history;
    @BeforeEach void setup() {
        var ds=new DriverManagerDataSource(System.getenv("PNKX_TEST_MYSQL_URL"),"root","pnkx_local_test_only");
        db=new JdbcTemplate(ds);manager=new DataSourceTransactionManager(ds);
        for(String table:List.of("px_ai_agent_archive","px_ai_agent_turn","px_ai_agent_session","px_ai_chat_message"))
            db.execute("drop table if exists "+table);
        for(String file:List.of("V1.8.3__ai_chat_history.sql","V1.9.15__ai_agent_conversations.sql"))
            new ResourceDatabasePopulator(new FileSystemResource("src/main/resources/db/migration/"+file)).execute(ds);
        compactor=new AgentContextCompactor();service=new AgentConversationService(db,manager,compactor);
        ReflectionTestUtils.setField(service,"enabled",true);
        history=new AiChatHistoryService(db);ReflectionTestUtils.setField(history,"conversations",service);
    }
    AiRequestContext ctx(String owner,String session,String turn) {
        return new AiRequestContext(owner,session,UUID.randomUUID().toString(),false,
                System.nanoTime()+Duration.ofSeconds(20).toNanos(),turn);
    }
    AgentState persisted(String owner,String session) {
        String json=db.queryForObject("select state_json from px_ai_agent_session where owner_id=? and session_id=?",String.class,owner,session);
        return json==null?null:JsonUtils.getJsonCodec().fromJson(json,AgentState.class);
    }
    LifeAssistantAgent.PlanReply simulate(AgentConversationService.Turn turn,String question,String response) {
        turn.prepare(mock(Model.class));
        var state=turn.store().get(turn.context.userId(),turn.context.sessionId(),"agent_state",AgentState.class).orElseThrow();
        state.contextMutable().add(Msg.builder().role(MsgRole.USER).textContent(question).build());
        state.contextMutable().add(Msg.builder().role(MsgRole.ASSISTANT).textContent(response).build());
        turn.store().save(turn.context.userId(),turn.context.sessionId(),"agent_state",state);turn.completed();
        return new LifeAssistantAgent.PlanReply(response,null);
    }
    LifeAssistantAgent agent(Endpoint endpoint,AgentConversationService conversations) {
        var reads=new LifeReadTools(mock(GlobalSearchService.class),mock(IPxBookkeepingBudgetService.class),
                mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
        var agent=new LifeAssistantAgent(client(endpoint),reads);ReflectionTestUtils.setField(agent,"conversations",conversations);return agent;
    }

    @Test void actualAgentRestoresAcrossInstancesWithoutReplayingFrontendHistory() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            endpoint.responses.add(answer("记住了"));
            agent(endpoint,service).answer("规则",List.of(),"我想周六去旅行",1L,ctx("7","s","t1"),auth(7));
            endpoint.requests.take();assertEquals(2,persisted("7","s").getContext().size());
            assertEquals(2,history.messages("7","s",null,50).size());
            assertThrows(AgentConversationService.Failure.class,()->agent(endpoint,service)
                    .answer("规则",List.of(),"我想周六去旅行",1L,ctx("7","s","t1"),auth(8)));
            var restarted=new AgentConversationService(db,manager,compactor);ReflectionTestUtils.setField(restarted,"enabled",true);
            endpoint.responses.add(answer("可以带雨伞"));
            var poisoned=AiMessages.history(List.of(Map.of("role","user","content","不存在的前端历史")));
            agent(endpoint,restarted).answer("规则",poisoned,"需要准备什么",1L,ctx("7","s","t2"),auth(7));
            var request=endpoint.requests.take();String messages=request.getJSONArray("messages").toJSONString();
            assertTrue(messages.contains("周六去旅行"));assertFalse(messages.contains("不存在的前端历史"));
            assertEquals(4,persisted("7","s").getContext().size());
            endpoint.responses.add(answer("新会话"));
            agent(endpoint,service).answer("规则",List.of(),"你好",1L,ctx("8","s","t1"),auth(8));
            assertFalse(endpoint.requests.take().getJSONArray("messages").toJSONString().contains("周六去旅行"));
        }
    }

    @Test void receiptsDeduplicateAndDifferentPayloadCannotReuseTurnId() {
        var first=ctx("7","s","t1");
        service.call(first,1L,"read","q",null,turn->simulate(turn,"q","a"));
        var replay=service.call(ctx("7","s","t1"),1L,"read","q",null,turn->{throw new AssertionError("must not run again");});
        assertEquals("a",replay.text());assertEquals(2,persisted("7","s").getContext().size());
        assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","t1"),1L,"read","changed",null,turn->null));
    }

    @Test void distributedLeaseRejectsSameSessionAndAllowsAnotherSession() throws Exception {
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();
        try {
            var running=pool.submit(()->service.call(ctx("7","s","t1"),1L,"read","q",null,turn->{
                entered.countDown();try{assertTrue(release.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){throw new RuntimeException(e);}
                return simulate(turn,"q","a");
            }));
            assertTrue(entered.await(5,TimeUnit.SECONDS));
            var second=new AgentConversationService(db,manager,compactor);ReflectionTestUtils.setField(second,"enabled",true);
            assertThrows(AgentConversationService.Failure.class,()->second.call(ctx("7","s","t2"),1L,"read","other",null,turn->null));
            second.call(ctx("7","other","t1"),1L,"read","independent",null,turn->simulate(turn,"independent","ok"));
            release.countDown();assertEquals("a",running.get(5,TimeUnit.SECONDS).text());
        }finally{release.countDown();pool.shutdownNow();}
    }

    @Test void clearFencesInflightSaveAndLateDisplayWrites() throws Exception {
        history.append("7","s","user","q",null,"t1");history.append("8","s","user","keep",null,"other");
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();
        try {
            var running=pool.submit(()->service.call(ctx("7","s","t1"),1L,"read","q",null,turn->{
                turn.prepare(mock(Model.class));entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}
                return new LifeAssistantAgent.PlanReply("late",null);
            }));
            assertTrue(entered.await(5,TimeUnit.SECONDS));assertEquals(1,history.clear("7","s"));
            release.countDown();assertThrows(ExecutionException.class,()->running.get(5,TimeUnit.SECONDS));
            assertNull(persisted("7","s"));assertEquals(0,history.messages("7","s",null,50).size());
            assertEquals(1,history.messages("8","s",null,50).size());
            assertThrows(AgentConversationService.Failure.class,()->history.append("7","s","assistant","late",null,"t1"));
            assertThrows(AgentConversationService.Failure.class,()->history.append("7","s","user","unknown late",null,"unknown"));
            assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","new"),1L,"read","q",null,turn->null));
            service.call(ctx("7","fresh","t2"),1L,"read","new",null,turn->simulate(turn,"new","ok"));
        }finally{release.countDown();pool.shutdownNow();}
    }

    @Test void historyIsIdempotentAndLegacyDisplayDeltasAreMergedExactlyOnce() {
        long first=((Number)history.append("7","s","user","q",null,"t1").get("id")).longValue();
        assertEquals(first,((Number)history.append("7","s","user","q",null,"t1").get("id")).longValue());
        service.call(ctx("7","s","t1"),1L,"read","q",null,turn->simulate(turn,"q","a"));
        history.append("7","s","assistant","client cannot overwrite canonical reply",null,"t1");
        assertEquals("a",history.messages("7","s",null,50).get(1).get("content"));
        history.append("7","s","user","legacy question",null,"legacy");
        history.append("7","s","assistant","legacy answer",null,"legacy");
        service.call(ctx("7","s","t2"),1L,"read","next",null,turn->simulate(turn,"next","next answer"));
        var texts=persisted("7","s").getContext().stream().map(Msg::getTextContent).toList();
        assertEquals(List.of("q","a","legacy question","legacy answer","next","next answer"),texts);
        service.call(ctx("7","s","t3"),1L,"read","third",null,turn->simulate(turn,"third","third answer"));
        assertEquals(8,persisted("7","s").getContext().size());
    }

    @Test void compactionArchivesOldTurnsAndInjectsSummaryAsData() {
        ReflectionTestUtils.setField(compactor,"maxMessages",8);ReflectionTestUtils.setField(compactor,"keepTurns",1);
        for(int i=0;i<5;i++){int index=i;service.call(ctx("7","s","t"+i),1L,"read","q"+i,null,turn->simulate(turn,"q"+index,"a"+index));}
        var model=mock(Model.class);var chunk=mock(ChatResponse.class);
        when(chunk.getContent()).thenReturn(List.of(TextBlock.builder().text("用户限制：周六；参考笔记 #11；草稿 #22 尚未确认。").build()));
        when(model.stream(anyList(),isNull(),any())).thenReturn(Flux.just(chunk));
        service.call(ctx("7","s","t5"),1L,"read","next",null,turn->{
            turn.prepare(model);
            var state=turn.store().get("7","s","agent_state",AgentState.class).orElseThrow();
            assertEquals(MsgRole.USER,state.getContext().get(0).getRole());assertTrue(AgentContextCompactor.isSummary(state.getContext().get(0)));
            state.contextMutable().add(Msg.builder().role(MsgRole.USER).textContent("next").build());
            state.contextMutable().add(Msg.builder().role(MsgRole.ASSISTANT).textContent("ok").build());
            turn.store().save("7","s","agent_state",state);turn.completed();return new LifeAssistantAgent.PlanReply("ok",null);
        });
        assertTrue(persisted("7","s").getSummary().contains("#11"));
        assertFalse(persisted("7","s").getContext().stream().anyMatch(AgentContextCompactor::isSummary));
        assertEquals(1,db.queryForObject("select count(*) from px_ai_agent_archive",Integer.class));
        history.clear("7","s");assertEquals(0,db.queryForObject("select count(*) from px_ai_agent_archive",Integer.class));
    }

    @Test void failedTurnDoesNotPersistPartialStateOrRetryItAutomatically() {
        service.call(ctx("7","s","t1"),1L,"read","q",null,turn->simulate(turn,"q","a"));
        assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","t2"),1L,"read","bad",null,turn->{
            turn.prepare(mock(Model.class));throw new IllegalStateException("offline");
        }));
        assertEquals(2,persisted("7","s").getContext().size());
        assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","t2"),1L,"read","bad",null,turn->null));
        service.call(ctx("7","s","t3"),1L,"read","fresh",null,turn->simulate(turn,"fresh","ok"));
        assertEquals(4,persisted("7","s").getContext().size());
    }
    @Test void actualToolMessagesSurviveSerializationAndNextAgentInstance() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            var search=mock(GlobalSearchService.class);
            when(search.search(anyString(),isNull(),isNull(),isNull(),isNull())).thenReturn(List.of(
                    new JSONObject().fluentPut("id",11).fluentPut("type","note").fluentPut("title","旅行清单")));
            var reads=new LifeReadTools(search,mock(IPxBookkeepingBudgetService.class),mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
            var first=new LifeAssistantAgent(client(endpoint),reads);ReflectionTestUtils.setField(first,"conversations",service);
            endpoint.responses.add(delta(Map.of("role","assistant","tool_calls",List.of(Map.of("index",0,"id","lookup","type","function",
                    "function",Map.of("name","life_search","arguments","{\"keyword\":\"旅行\",\"type\":\"\"}")))),"tool_calls")+"data: [DONE]\n\n");
            endpoint.responses.add(answer("笔记 #11 是旅行清单。"));
            first.answer("规则",List.of(),"找旅行笔记",1L,ctx("7","s","t1"),auth(7));endpoint.requests.take();endpoint.requests.take();
            assertTrue(persisted("7","s").getContext().stream().flatMap(m->m.getContent().stream()).anyMatch(ToolUseBlock.class::isInstance));
            endpoint.responses.add(answer("上一条参考了笔记 #11。"));
            agent(endpoint,service).answer("规则",List.of(),"上条查的是哪篇",1L,ctx("7","s","t2"),auth(7));
            String request=endpoint.requests.take().toJSONString();assertTrue(request.contains("lookup"));assertTrue(request.contains("旅行清单"));
            verify(search,times(1)).search(anyString(),isNull(),isNull(),isNull(),isNull());
        }
    }

    @Test void expiredOldLeaseCannotOverwriteNewInstanceResult() {
        assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","old"),1L,"read","old question",null,turn->{
            turn.prepare(mock(Model.class));
            db.update("update px_ai_agent_session set lease_until=date_sub(now(6),interval 1 second) where owner_id='7' and session_id='s'");
            service.call(ctx("7","s","new"),1L,"read","new question",null,next->simulate(next,"new question","new answer"));
            assertThrows(AgentConversationService.Failure.class,()->turn.model(mock(Model.class)).stream(List.of(),null,null).collectList().block());
            // Throwing here must not release or change the already committed replacement's state.
            throw new AgentConversationService.Failure("old fenced");
        }));
        assertEquals(List.of("new question","new answer"),persisted("7","s").getContext().stream().map(Msg::getTextContent).toList());
    }

    @Test void summaryFailureLeavesOriginalContextAndArchiveUntouched() {
        ReflectionTestUtils.setField(compactor,"maxMessages",8);
        for(int i=0;i<5;i++){int index=i;service.call(ctx("7","s","t"+i),1L,"read","q"+i,null,turn->simulate(turn,"q"+index,"a"+index));}
        var before=JsonUtils.getJsonCodec().toJson(persisted("7","s"));
        var model=mock(Model.class);when(model.stream(anyList(),isNull(),any())).thenReturn(Flux.error(new IllegalStateException("summary offline")));
        assertThrows(AgentConversationService.Failure.class,()->service.call(ctx("7","s","summary"),1L,"read","next",null,turn->{turn.prepare(model);return null;}));
        assertEquals(before,JsonUtils.getJsonCodec().toJson(persisted("7","s")));
        assertEquals(0,db.queryForObject("select count(*) from px_ai_agent_archive",Integer.class));
    }

    @Test void lastPlanReferenceSurvivesRestartAndIsScopedToOwner() {
        service.call(ctx("7","s","plan"),1L,"plan","prepare",null,turn->{
            turn.prepare(mock(Model.class));
            return new LifeAssistantAgent.PlanReply("草稿已准备",new JSONObject().fluentPut("id","plan-a"));
        });
        var restarted=new AgentConversationService(db,manager,compactor);ReflectionTestUtils.setField(restarted,"enabled",true);
        restarted.call(ctx("7","s","follow"),1L,"plan","改成周日",null,turn->{
            assertEquals("plan-a",turn.lastPlanId());return simulate(turn,"改成周日","准备修订");
        });
        restarted.call(ctx("8","s","other"),1L,"read","q",null,turn->{
            assertNull(turn.lastPlanId());return simulate(turn,"q","a");
        });
    }

    @Test void draftGuardRejectsAnOldTurnAfterClear() {
        var context=ctx("7","s","draft");
        assertThrows(AgentConversationService.Failure.class,()->service.call(context,1L,"plan","q",null,turn->{
            turn.prepare(mock(Model.class));service.guardDraftWrite(context);
            history.clear("7","s");
            assertThrows(AgentConversationService.Failure.class,()->service.guardDraftWrite(context));
            return new LifeAssistantAgent.PlanReply("late",null);
        }));
        assertNull(persisted("7","s"));
    }

}

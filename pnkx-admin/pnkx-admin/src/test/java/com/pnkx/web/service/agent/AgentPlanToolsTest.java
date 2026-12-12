package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.*;
import com.pnkx.ai.AiClientProtocolTest.Endpoint;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.pnkx.ai.AiClientProtocolTest.*;
import static com.pnkx.web.service.agent.LifeAssistantAgentTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgentPlanToolsTest {
    JSONObject preview() {return JSON.parseObject("{\"id\":\"c26efeff-3fa0-42b4-ae51-a0a142aa1257\",\"revision\":0,\"status\":\"awaiting_confirmation\"}");}
    String arguments() {return "{\"title\":\"周末安排\",\"steps\":[{\"toolCode\":\"todo.create\",\"input\":{\"content\":\"买菜\"}},{\"toolCode\":\"todo.create\",\"input\":{\"content\":\"散步\"}}]}";}
    String toolCall() {
        return delta(Map.of("role","assistant","tool_calls",List.of(Map.of("index",0,"id","prepare-1","type","function",
                "function",Map.of("name","prepare_operation_plan","arguments",arguments())))),"tool_calls")+"data: [DONE]\n\n";
    }
    LifeAssistantAgent agent(Endpoint endpoint,AgentPlanService service) {
        var reads=new LifeReadTools(mock(GlobalSearchService.class),mock(IPxBookkeepingBudgetService.class),
                mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
        var agent=new LifeAssistantAgent(client(endpoint),reads);
        ReflectionTestUtils.setField(agent,"planTools",new AgentPlanTools(service));return agent;
    }
    @Test void actualReactPlanToolReturnsDurablePreviewAndNeverExposesExecuteOrConfirm() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            var service=mock(AgentPlanService.class);when(service.prepare(any(),any())).thenReturn(preview());
            endpoint.responses.add(toolCall());endpoint.responses.add(answer("已准备草稿，请核对确认。"));
            var result=agent(endpoint,service).plan("规则",List.of(),"帮我创建两个待办",1L,context("7"),auth(7),null);
            assertEquals(preview().getString("id"),result.plan().getString("id"));
            verify(service).prepare(argThat(body->body.getJSONArray("steps").size()==2),any());
            JSONObject first=endpoint.requests.poll(1,TimeUnit.SECONDS),second=endpoint.requests.poll(1,TimeUnit.SECONDS);
            assertNotNull(first);assertNotNull(second);assertEquals(6,first.getJSONArray("tools").size());
            for(Object value:first.getJSONArray("tools")) {
                String name=((JSONObject)value).getJSONObject("function").getString("name");
                assertFalse(name.contains("execute")||name.contains("confirm"));
            }
            assertTrue(second.getJSONArray("messages").stream().map(x->(JSONObject)x)
                    .anyMatch(x->"tool".equals(x.getString("role"))&&x.getString("content").contains("requiresConfirmation")));
            verifyNoMoreInteractions(service);
        }
    }
    @Test void modelFailureAfterDraftCommitKeepsReviewablePlanInsteadOfRetrying() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            var service=mock(AgentPlanService.class);when(service.prepare(any(),any())).thenReturn(preview());
            endpoint.responses.add(toolCall());endpoint.responses.add("{\"error\":{\"message\":\"fixture\"}}");
            endpoint.statuses.add(200);endpoint.statuses.add(401);
            var reply=agent(endpoint,service).plan("规则",List.of(),"两个待办",1L,context("7"),auth(7),null);
            assertNotNull(reply.plan());assertTrue(reply.text().contains("尚未执行"));
            verify(service,times(1)).prepare(any(),any());
        }
    }
    @Test void toolRejectsIdentityInjectionAndLoadsActivePlanUsingCapturedSession() {
        var service=mock(AgentPlanService.class);var tools=new AgentPlanTools(service);var ctx=context("7");
        var session=tools.forRequest(auth(7),ctx,null);
        var injected=JSON.parseObject(arguments());injected.put("userId","8");
        var result=session.tools().get(0).callAsync(ToolCallParam.builder().input(injected).build()).block();
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR,result.getState());assertFalse(session.attempted());
        verifyNoInteractions(service);
        when(service.getForSession("old",ctx)).thenReturn(preview());
        assertNotNull(tools.forRequest(auth(7),ctx,"old").active());verify(service).getForSession("old",ctx);
        assertThrows(Exception.class,()->tools.forRequest(auth(8),ctx,"old"));
    }
    @Test void planningRolloutUsesDefaultModelOnlyAfterApplyingAllowlists() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            var service=mock(AgentPlanService.class);var agent=agent(endpoint,service);
            ReflectionTestUtils.setField(agent,"enabled",true);ReflectionTestUtils.setField(agent,"planningEnabled",true);
            ReflectionTestUtils.setField(agent,"userIds","7");ReflectionTestUtils.setField(agent,"modelIds","1");
            Long selected=agent.selectModel(context("7"),null);assertEquals(1L,selected);
            assertTrue(agent.planningEligible(context("7"),selected));
            assertFalse(agent.planningEligible(context("8"),selected));
            assertFalse(agent.planningEligible(context("7"),2L));
        }
    }
}

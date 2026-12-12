package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.*;
import com.pnkx.ai.AiClientProtocolTest.Endpoint;
import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static com.pnkx.ai.AiClientProtocolTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class LifeAssistantAgentTest {
    GlobalSearchService search=mock(GlobalSearchService.class);
    IPxBookkeepingBudgetService budgets=mock(IPxBookkeepingBudgetService.class);
    IPxBookkeepingRecordService records=mock(IPxBookkeepingRecordService.class);
    CalendarAggregateService calendar=mock(CalendarAggregateService.class);
    LifeReadTools tools=new LifeReadTools(search,budgets,records,calendar);
    static Authentication auth(long id) {
        SysUser user=new SysUser();user.setUserId(id);user.setUserName("fixture");
        return new UsernamePasswordAuthenticationToken(new LoginUser(user,Set.of()),"fixture",List.of());
    }
    static AiRequestContext context(String userId) {
        return AiRequestContext.create(userId,"session","request",false,Duration.ofSeconds(15));
    }
    static ToolCallParam input(Map<String,Object> input) {return ToolCallParam.builder().input(input).build();}
    @AfterEach void clear() {SecurityContextHolder.clearContext();}

    @Test void realReactLoopCallsTwoReadToolsAndUsesTheirResults() throws Exception {
        try(Endpoint endpoint=new Endpoint()) {
            when(search.search(eq("旅行"),isNull(),isNull(),isNull(),isNull())).thenAnswer(invocation->{
                assertEquals("7",SecurityUtils.getUserId());
                return List.of(new JSONObject().fluentPut("id",11).fluentPut("type","note").fluentPut("title","旅行清单"));
            });
            PxBookkeepingBudget b=new PxBookkeepingBudget();b.setCreateBy("7");b.setId(12L);b.setTypeId(0L);
            b.setRemaining(new java.math.BigDecimal("800"));
            when(budgets.getBudgetStatus("2026-12")).thenAnswer(invocation->{assertEquals("7",SecurityUtils.getUserId());return List.of(b);});
            var calls=List.of(
                Map.of("index",0,"id","call-search","type","function","function",Map.of("name","life_search","arguments","{\"keyword\":\"旅行\",\"type\":\"\"}")),
                Map.of("index",1,"id","call-budget","type","function","function",Map.of("name","budget_query","arguments","{\"month\":\"2026-12\"}")));
            endpoint.responses.add(delta(Map.of("role","assistant","tool_calls",calls),"tool_calls")+"data: [DONE]\n\n");
            endpoint.responses.add(answer("根据笔记 #11 和预算 #12，可用预算800元。"));
            LifeAssistantAgent agent=new LifeAssistantAgent(client(endpoint),tools);
            var progress = new java.io.ByteArrayOutputStream();
            String answer=agent.answer("可信规则",List.of(),"结合旅行笔记和预算给建议",1L,context("7"),auth(7),new AgentToolProgress(progress));
            assertTrue(progress.toString().contains("搜索生活内容"));
            assertTrue(progress.toString().contains("查询预算"));
            assertEquals(4, progress.toString().split("event: tool-progress", -1).length - 1);
            assertTrue(answer.contains("800"));
            JSONObject first=endpoint.requests.poll(1,TimeUnit.SECONDS), second=endpoint.requests.poll(1,TimeUnit.SECONDS);
            assertNotNull(first);assertNotNull(second);
            assertEquals(4,first.getJSONArray("tools").size());
            var toolMessages=second.getJSONArray("messages").stream().map(x->(JSONObject)x)
                    .filter(x->"tool".equals(x.getString("role"))).toList();
            assertEquals(2,toolMessages.size());
            assertTrue(toolMessages.stream().anyMatch(x->x.getString("content").contains("旅行清单")));
            assertTrue(toolMessages.stream().anyMatch(x->x.getString("content").contains("800")));
            verify(search).search(eq("旅行"),isNull(),isNull(),isNull(),isNull());verify(budgets).getBudgetStatus("2026-12");
            verifyNoInteractions(records,calendar);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }

    @Test void rolloutRequiresExplicitUsersModelsAndReadOnlyIntent() {
        LifeAssistantAgent agent=new LifeAssistantAgent(mock(AiClient.class),tools);
        assertFalse(agent.eligible(context("7"),1L,"chat",null));
        ReflectionTestUtils.setField(agent,"enabled",true);
        ReflectionTestUtils.setField(agent,"userIds","7");ReflectionTestUtils.setField(agent,"modelIds","1");
        assertTrue(agent.eligible(context("7"),1L,"chat",null));
        assertTrue(agent.eligible(context("7"),1L,"budget_manage","query"));
        assertFalse(agent.eligible(context("7"),1L,"budget_manage","set"));
        assertFalse(agent.eligible(context("7"),1L,"bookkeeping",null));
        assertFalse(agent.eligible(context("8"),1L,"chat",null));
        assertFalse(agent.eligible(context("7"),null,"chat",null));
        assertFalse(agent.eligible(context("7"),2L,"chat",null));
    }

    @Test void identityCannotBeInjectedAndEveryRegisteredToolIsReadOnly() {
        assertThrows(IllegalArgumentException.class,()->tools.forRequest(auth(8),context("7"),8));
        var list=tools.forRequest(auth(7),context("7"),8);assertEquals(4,list.size());
        assertTrue(list.stream().allMatch(io.agentscope.core.tool.AgentTool::isReadOnly));
        var result=list.get(0).callAsync(input(Map.of("keyword","x","type","","userId","8"))).block();
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR,result.getState());
        verifyNoInteractions(search,budgets,records,calendar);
    }

    @Test void toolsEnforceQuotaDateRangeAndConcurrentIdentity() throws Exception {
        var seven=tools.forRequest(auth(7),context("7"),1);
        assertNotNull(seven.get(3).callAsync(input(Map.of("startDate","2026-01-01","endDate","2026-12-31"))).block());
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR,
                seven.get(0).callAsync(input(Map.of("keyword","x","type",""))).block().getState());
        verifyNoInteractions(calendar,search);
        when(search.search(anyString(),isNull(),isNull(),isNull(),isNull())).thenAnswer(invocation->List.of(new JSONObject()
                .fluentPut("id",1).fluentPut("title",SecurityUtils.getUserId()).fluentPut("type","note")));
        var a=tools.forRequest(auth(7),context("7"),8).get(0).callAsync(input(Map.of("keyword","a","type","")));
        var b=tools.forRequest(auth(8),context("8"),8).get(0).callAsync(input(Map.of("keyword","b","type","")));
        var both=reactor.core.publisher.Mono.zip(a,b).block();
        assertTrue(JSONObject.toJSONString(both.getT1().getOutput()).contains("7"));
        assertTrue(JSONObject.toJSONString(both.getT2().getOutput()).contains("8"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void workerSecurityContextIsRestoredEvenWhenDomainQueryFails() {
        when(search.search(anyString(),isNull(),isNull(),isNull(),isNull())).thenThrow(new IllegalStateException("fixture"));
        tools.forRequest(auth(7),context("7"),8).get(0).callAsync(input(Map.of("keyword","x","type","")))
                .doOnNext(result -> {
                    assertNull(SecurityContextHolder.getContext().getAuthentication());
                    assertEquals(io.agentscope.core.message.ToolResultState.ERROR,result.getState());
                }).block();
    }

    @Test void spendingReadsOnlyCapturedOwnerAndExcludesTransfers() {
        var expense=new com.pnkx.life.domain.po.PxBookkeepingRecord();expense.setType(1L);
        var category=new com.pnkx.life.domain.po.PxBookkeepingClassification();
        category.setTypeName("餐饮");category.setTypeDifference("1");expense.setTypeObject(category);
        expense.setMoney(new java.math.BigDecimal("30.00"));
        var transfer=new com.pnkx.life.domain.po.PxBookkeepingRecord();transfer.setType(0L);
        transfer.setMoney(new java.math.BigDecimal("100.00"));
        when(records.selectOwnedPxBookkeepingRecords(any())).thenAnswer(call->{
            var query=(com.pnkx.life.domain.po.PxBookkeepingRecord)call.getArgument(0);
            assertEquals("7",query.getCreateBy());assertEquals("2026-12-01",query.getParams().get("beginTime"));
            assertEquals("2026-12-31",query.getParams().get("endTime"));
            return List.of(expense,transfer);
        });
        var result=tools.forRequest(auth(7),context("7"),8).get(2).callAsync(input(Map.of("month","2026-12"))).block();
        String text=((io.agentscope.core.message.TextBlock)result.getOutput().get(0)).getText();
        var data=JSONObject.parseObject(text);
        assertEquals(0,new java.math.BigDecimal("30").compareTo(data.getBigDecimal("expense")));
        assertEquals("本人",data.getString("scope"));assertFalse(data.getBooleanValue("truncated"));
    }

}

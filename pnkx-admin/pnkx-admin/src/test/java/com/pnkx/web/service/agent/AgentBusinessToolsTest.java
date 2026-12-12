package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.*;
import com.pnkx.life.service.*;
import com.pnkx.web.service.operation.OperationPlanService;
import com.pnkx.web.service.search.GlobalSearchService;
import io.agentscope.core.message.*;
import io.agentscope.core.tool.*;
import org.junit.jupiter.api.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDate;
import java.util.*;
import static com.pnkx.web.service.agent.LifeAssistantAgentTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AgentBusinessToolsTest {
    IPxToDoService todos=mock(IPxToDoService.class);
    IPxNoteService notes=mock(IPxNoteService.class);
    IPxDiaryService diaries=mock(IPxDiaryService.class);
    OperationPlanService plans=mock(OperationPlanService.class);
    AgentBusinessQueries queries=new AgentBusinessQueries(todos,notes,diaries,plans);
    LifeReadTools reads=new LifeReadTools(mock(GlobalSearchService.class),mock(IPxBookkeepingBudgetService.class),
            mock(IPxBookkeepingRecordService.class),mock(CalendarAggregateService.class));
    @BeforeEach void setup(){ReflectionTestUtils.setField(reads,"businessQueries",queries);}
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
    AgentTool tool(String name,int budget){return reads.forRequest(auth(7),context("7"),budget).stream().filter(t->t.getName().equals(name)).findFirst().orElseThrow();}
    ToolResultBlock call(String name,Map<String,Object> args){return tool(name,8).callAsync(input(args)).block();}
    String text(ToolResultBlock result){return ((TextBlock)result.getOutput().getFirst()).getText();}
    Map<String,Object> page(){return Map.of("keyword","买菜","status","open","startDate","2026-12-01","endDate","2026-12-07","page",1,"pageSize",2);}
    static PxToDo todo(long id,String owner){var t=new PxToDo();t.setId(id);t.setCreateBy(owner);t.setContent("买菜");t.setStatus(false);return t;}

    @Test void filtersAndLookaheadArePassedToDomainOnAuthenticatedWorker() {
        when(todos.selectAiPage(eq("买菜"),eq(false),eq(LocalDate.parse("2026-12-01")),eq(LocalDate.parse("2026-12-07")),eq(1),eq(2)))
                .thenAnswer(inv->{assertEquals("7",SecurityUtils.getUserId());return List.of(todo(1,"7"),todo(2,"7"),todo(3,"7"));});
        var result=call("todo_query",page());assertNotEquals(ToolResultState.ERROR,result.getState());
        var json=JSON.parseObject(text(result));assertTrue(json.getBooleanValue("hasMore"));assertEquals(2,json.getJSONArray("items").size());
        assertEquals(AgentBusinessQueries.snapshot(todo(1,"7")),json.getJSONArray("items").getJSONObject(0).getString("snapshot"));
        assertFalse(text(result).contains("createBy"));assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test void applicationWiresBusinessQueriesIntoTheExistingToolkit() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withBean(LifeReadTools.class).withBean(AgentBusinessQueries.class)
                .withInitializer(app->{
                    var beans=app.getBeanFactory();beans.registerSingleton("todos",todos);beans.registerSingleton("notes",notes);
                    beans.registerSingleton("diaries",diaries);beans.registerSingleton("plans",plans);
                    beans.registerSingleton("search",mock(GlobalSearchService.class));
                    beans.registerSingleton("budgets",mock(IPxBookkeepingBudgetService.class));
                    beans.registerSingleton("records",mock(IPxBookkeepingRecordService.class));
                    beans.registerSingleton("calendar",mock(CalendarAggregateService.class));
                })
                .run(app->{assertNull(app.getStartupFailure());assertEquals(7,app.getBean(LifeReadTools.class).forRequest(auth(7),context("7"),8).size());});
    }

    @Test void sevenReadToolsShareOneBudgetAndRejectIdentityInjection() {
        var tools=reads.forRequest(auth(7),context("7"),1);assertEquals(7,tools.size());assertTrue(tools.stream().allMatch(AgentTool::isReadOnly));
        when(todos.selectAiPage(any(),any(),any(),any(),anyInt(),anyInt())).thenReturn(List.of());
        AgentTool query=tools.stream().filter(t->t.getName().equals("todo_query")).findFirst().orElseThrow();
        assertNotEquals(ToolResultState.ERROR,query.callAsync(input(page())).block().getState());
        AgentTool detail=tools.stream().filter(t->t.getName().equals("life_record_detail")).findFirst().orElseThrow();
        assertEquals(ToolResultState.ERROR,detail.callAsync(input(Map.of("type","todo","id","1"))).block().getState());
        verify(todos,never()).selectPxToDoById(anyLong());
        var injected=new HashMap<>(page());injected.put("userId","8");assertEquals(ToolResultState.ERROR,call("todo_query",injected).getState());
        var invalid=new HashMap<>(page());invalid.put("pageSize",2.5);assertEquals(ToolResultState.ERROR,call("todo_query",invalid).getState());
        verify(todos,times(1)).selectAiPage(any(),any(),any(),any(),anyInt(),anyInt());
    }

    @Test void detailsReauthorizeAndDoNotReturnHiddenFields() {
        var other=todo(8,"8");other.setContent("other-private");when(todos.selectPxToDoById(8L)).thenReturn(other);
        assertEquals(ToolResultState.ERROR,call("life_record_detail",Map.of("type","todo","id","8")).getState());
        var diary=new PxDiary();diary.setCreateBy("8");diary.setContent("other-private");when(diaries.selectPxDiaryById(9L)).thenReturn(diary);
        assertEquals(ToolResultState.ERROR,call("life_record_detail",Map.of("type","diary","id","9")).getState());
        when(notes.selectPxNoteById(4L)).thenThrow(new ServiceException("not shared"));
        assertEquals(ToolResultState.ERROR,call("life_record_detail",Map.of("type","note","id","4")).getState());
        var note=new PxNote();note.setId(5L);note.setTitle("shared note");note.setContent("a".repeat(6100));note.setRemark("hidden-remark");
        when(notes.selectPxNoteById(5L)).thenAnswer(inv->{assertEquals("7",SecurityUtils.getUserId());return note;});
        var output=JSON.parseObject(text(call("life_record_detail",Map.of("type","note","id","5"))));
        assertEquals(6000,output.getString("content").length());assertTrue(output.getBooleanValue("truncated"));assertFalse(output.toJSONString().contains("hidden-remark"));
        assertEquals(ToolResultState.ERROR,call("life_record_detail",Map.of("type","medicine","id","5")).getState());
    }

    @Test void planQueryIsOwnerScopedReadOnlyAndProjectsOnlyStatus() {
        when(plans.get("plan-1","7")).thenAnswer(inv->{assertEquals("7",SecurityUtils.getUserId());return JSON.parseObject("{\"id\":\"plan-1\",\"status\":\"failed\",\"revision\":2,\"steps\":[{\"step_number\":1,\"tool_code\":\"todo.update\",\"status\":\"failed\",\"input_json\":\"private-input\",\"result_json\":\"private-result\",\"error_msg\":\"private-error\"}]}");});
        var result=call("operation_plan_query",Map.of("planId","plan-1"));assertNotEquals(ToolResultState.ERROR,result.getState());
        assertTrue(text(result).contains("failed"));assertFalse(text(result).contains("private-"));
        verify(plans).get("plan-1","7");verifyNoMoreInteractions(plans);
    }

    static JSONObject mutation(String code,String id){return JSON.parseObject("{\"title\":\"变更草稿\",\"steps\":[{\"toolCode\":\""+code+"\",\"input\":{\"todoId\":\""+id+"\",\"expectedSnapshot\":\""+"a".repeat(64)+"\"}}]}");}
    @Test void mutationSchemaAndNormalizationRejectUnsafeOrAmbiguousPlans() {
        var body=mutation("todo.update","7");assertThrows(ServiceException.class,()->AgentPlanService.normalize(body));
        body.getJSONArray("steps").getJSONObject(0).getJSONObject("input").put("newContent","新内容");
        assertEquals("7",AgentPlanService.normalize(body).getJSONArray("steps").getJSONObject(0).getJSONObject("input").getString("todoId"));
        var injected=JSON.parseObject(body.toJSONString());injected.getJSONArray("steps").getJSONObject(0).getJSONObject("input").put("targetHashes",List.of("forged"));
        assertThrows(ServiceException.class,()->AgentPlanService.normalize(injected));
        body.getJSONArray("steps").add(JSON.parseObject(body.getJSONArray("steps").getJSONObject(0).toJSONString()));
        assertThrows(ServiceException.class,()->AgentPlanService.normalize(body));
        var deletion=mutation("todo.delete","7");deletion.getJSONArray("steps").add(mutation("todo.complete","8").getJSONArray("steps").get(0));
        assertThrows(ServiceException.class,()->AgentPlanService.normalize(deletion));
        assertDoesNotThrow(()->AgentPlanService.normalize(mutation("todo.delete","7")));
        var schema=new AgentPlanTools(mock(AgentPlanService.class)).forRequest(auth(7),context("7"),null).tools().getFirst().getParameters();
        String encoded=JSON.toJSONString(schema);assertTrue(encoded.contains("expectedSnapshot"));assertTrue(encoded.contains("todo.complete"));assertFalse(encoded.contains("targetHashes"));
    }
}

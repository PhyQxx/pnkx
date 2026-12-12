package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.core.domain.BaseEntity;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.service.*;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import com.pnkx.web.service.operation.OperationPlanService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/** Data-only projections. Authentication is restored by LifeReadTools on the executing worker. */
@Service
public class AgentBusinessQueries {
    private final IPxToDoService todos;
    private final IPxNoteService notes;
    private final IPxDiaryService diaries;
    private final OperationPlanService plans;

    public AgentBusinessQueries(IPxToDoService todos, IPxNoteService notes, IPxDiaryService diaries,
                                OperationPlanService plans) {
        this.todos=todos;this.notes=notes;this.diaries=diaries;this.plans=plans;
    }

    public Object todos(Map<String,Object> input) {
        String keyword = string(input,"keyword",100);
        String status = string(input,"status",16);
        if (!Set.of("all","open","completed").contains(status)) throw new IllegalArgumentException();
        String start = string(input,"startDate",10), end = string(input,"endDate",10);
        if (start.isEmpty() != end.isEmpty()) throw new IllegalArgumentException();
        LocalDate from = start.isEmpty()?null:LocalDate.parse(start), to = end.isEmpty()?null:LocalDate.parse(end);
        int page = integer(input,"page",1,50), size = integer(input,"pageSize",1,20);
        var rows = todos.selectAiPage(keyword,"all".equals(status)?null:"completed".equals(status),from,to,page,size);
        return Map.of("source","todo_query","scope","本人待办（含子任务）","page",page,"pageSize",size,
                "items",rows.stream().limit(size).map(row -> todoView(row)
                        .fluentPut("content",clip(row.getContent(),240)).fluentPut("label",clip(row.getLabel(),60))
                        .fluentPut("truncated",longer(row.getContent(),240)||longer(row.getLabel(),60))).toList(),
                "hasMore",rows.size()>size,"dateBasis","计划开始日期；开始为空时使用计划结束日期，日期筛选不含未排期事项");
    }

    public Object detail(Map<String,Object> input) {
        String type = string(input,"type",16);
        long id = id(input,"id");
        JSONObject result;
        switch(type) {
            case "todo" -> {
                var todo=todos.selectPxToDoById(id);requireOwn(todo);
                result=todoView(todo);
            }
            case "note" -> {
                // The domain service checks explicit note sharing as well as ownership.
                var note=notes.selectPxNoteById(id);
                if(note==null)throw new IllegalArgumentException();
                result=new JSONObject().fluentPut("id",id).fluentPut("title",clip(note.getTitle(),255))
                        .fluentPut("content",clip(note.getContent(),6000))
                        .fluentPut("truncated",longer(note.getContent(),6000));
            }
            case "diary" -> {
                var diary=diaries.selectPxDiaryById(id);requireOwn(diary);
                result=new JSONObject().fluentPut("id",id).fluentPut("title",clip(diary.getTitle(),255))
                        .fluentPut("date",diary.getDate()).fluentPut("content",clip(diary.getContent(),6000))
                        .fluentPut("truncated",longer(diary.getContent(),6000));
            }
            default -> throw new IllegalArgumentException();
        }
        result.put("source","life_record_detail");result.put("type",type);
        return result;
    }

    public Object plan(Map<String,Object> input) {
        String id=string(input,"planId",64);
        if(!id.matches("[A-Za-z0-9_-]{1,64}"))throw new IllegalArgumentException();
        JSONObject source=plans.get(id,SecurityUtils.getUserId());
        var steps=source.getJSONArray("steps").toJavaList(JSONObject.class).stream().map(row ->
                new JSONObject().fluentPut("number",row.get("step_number"))
                        .fluentPut("toolCode",row.get("tool_code")).fluentPut("status",row.get("status"))).toList();
        // Do not send raw inputs, results, error stacks or confirmation credentials to the model.
        return new JSONObject().fluentPut("source","operation_plan_query").fluentPut("id",source.get("id"))
                .fluentPut("title",clip(source.getString("title"),255)).fluentPut("status",source.get("status"))
                .fluentPut("revision",source.get("revision")).fluentPut("expiresAt",source.get("expires_at"))
                .fluentPut("replacementId",source.get("replacement_id")).fluentPut("steps",steps);
    }

    static JSONObject todoView(PxToDo todo) {
        return new JSONObject().fluentPut("id",todo.getId()).fluentPut("type","todo")
                .fluentPut("content",clip(todo.getContent(),2000)).fluentPut("truncated",longer(todo.getContent(),2000))
                .fluentPut("done",Boolean.TRUE.equals(todo.getStatus())).fluentPut("label",clip(todo.getLabel(),100))
                .fluentPut("planStartTime",todo.getPlanStartTime()).fluentPut("planEndTime",todo.getPlanEndTime())
                .fluentPut("parentId",todo.getParentId()).fluentPut("version",todo.getVersion())
                .fluentPut("snapshot",snapshot(todo));
    }

    static String snapshot(PxToDo todo) {return ShoppingWorkflowService.hash(JSON.toJSONString(todo));}
    private static void requireOwn(BaseEntity row) {
        if(row==null || !Objects.equals(SecurityUtils.getUserId(),row.getCreateBy()))throw new IllegalArgumentException();
    }
    private static String clip(String value,int max) {return value==null?null:value.substring(0,Math.min(value.length(),max));}
    private static boolean longer(String value,int max) {return value!=null&&value.length()>max;}
    private static String string(Map<String,Object> input,String key,int max) {
        if(!(input.get(key) instanceof String value)||value.length()>max)throw new IllegalArgumentException();
        return value.trim();
    }
    private static long id(Map<String,Object> input,String key) {
        String value=string(input,key,19);
        if(!value.matches("[1-9][0-9]{0,18}"))throw new IllegalArgumentException();
        return Long.parseLong(value);
    }
    private static int integer(Map<String,Object> input,String key,int min,int max) {
        if(!(input.get(key) instanceof Number n)||n.doubleValue()!=n.intValue()||n.intValue()<min||n.intValue()>max)
            throw new IllegalArgumentException();
        return n.intValue();
    }
}

package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.mapper.PxToDoMapper;
import com.pnkx.life.service.IPxToDoService;
import com.pnkx.life.service.IPxLifeReminderService;
import com.pnkx.life.service.IPxAutomationService;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.utils.SecurityUtils;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 待办事项Service业务层处理
 *
 * @author phy
 * @date 2021-04-13
 */
@Service
public class PxToDoServiceImpl implements IPxToDoService {
    @jakarta.annotation.Resource private AssignmentService assignments;


    @Resource
    private PxToDoMapper pxToDoMapper;
    @Resource private org.springframework.jdbc.core.JdbcTemplate shoppingTodoDb;
    @Resource private com.pnkx.system.service.ISysDataGroupService spaces;

    @Resource
    private DataPermissionService dataPermissionService;
    @Resource
    private IPxLifeReminderService lifeReminderService;
    @Resource
    private IPxAutomationService automationService;

    @Override
    public List<PxToDo> selectAiPage(String keyword, Boolean completed, java.time.LocalDate start,
                                   java.time.LocalDate end, int page, int pageSize) {
        String owner = SecurityUtils.getUserId();
        if (owner == null || owner.isBlank() || page < 1 || page > 50 || pageSize < 1 || pageSize > 20
                || keyword == null || keyword.length() > 100 || (start == null) != (end == null)
                || (start != null && (end.isBefore(start) || java.time.temporal.ChronoUnit.DAYS.between(start,end) > 90)))
            throw new ServiceException("待办查询范围无效");
        return pxToDoMapper.selectAiPage(owner, keyword, completed, start == null ? null : start.toString(),
                end == null ? null : end.plusDays(1).toString(), pageSize + 1, (page - 1) * pageSize);
    }

    /**
     * 查询待办事项
     *
     * @param id 待办事项ID
     * @return 待办事项
     */
    @Override
    public PxToDo selectPxToDoById(Long id) {
        return pxToDoMapper.selectPxToDoById(id);
    }

    /**
     * 查询待办事项列表
     *
     * @param pxToDo 待办事项
     * @return 待办事项
     */
    @Override
    @DataScopeSelf(module = "todo")
    public List<PxToDo> selectPxToDoList(PxToDo pxToDo) {
        if (pxToDo.getParams().containsKey("date")) {
            String date = pxToDo.getParams().get("date").toString();
            // 创建一个日期时间格式化对象
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            // 解析字符串到LocalDateTime对象
            LocalDateTime dateTime = LocalDateTime.parse(date, formatter);
            // 加一个月
            LocalDateTime plusMonth = dateTime.plusMonths(1);
            pxToDo.getParams().put("endDate", plusMonth.format(formatter));
            // 减一个月
            LocalDateTime minusMonth = dateTime.minusMonths(1);
            pxToDo.getParams().put("startDate", minusMonth.format(formatter));
        }
        return pxToDoMapper.selectPxToDoList(pxToDo);
    }

    /**
     * 新增待办事项
     *
     * @param pxToDo 待办事项
     * @return 结果
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor=Exception.class)
    public int insertPxToDo(PxToDo pxToDo) {
        validateAssignee(pxToDo.getCreateBy(),pxToDo.getPerformer());
        if (pxToDo.getClientUuid() != null && !pxToDo.getClientUuid().isBlank()) {
            PxToDo existing = pxToDoMapper.selectByClientUuid(pxToDo.getClientUuid());
            if (existing != null) {
                if(!java.util.Objects.equals(existing.getCreateBy(),pxToDo.getCreateBy()))throw new ServiceException("请求标识已被其他对象使用");
                pxToDo.setId(existing.getId());
                return 1;
            }
        }
        pxToDo.setCreateTime(DateUtils.getNowDate());
        int rows=pxToDoMapper.insertPxToDo(pxToDo);
        if(rows>0 && assignments!=null) assignments.record("todo",pxToDo.getId(),pxToDo.getCreateBy(),null,pxToDo.getPerformer(),pxToDo.getCreateBy(),"create","创建待办时分配执行者");
        return rows;
    }

    /**
     * 修改待办事项
     *
     * @param pxToDo 待办事项
     * @return 结果
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor=Exception.class)
    public int updatePxToDo(PxToDo pxToDo) {
        PxToDo before = pxToDo.getId() == null ? null : pxToDoMapper.lockById(pxToDo.getId());
        requireSharedWrite(before);
        if (ShoppingTodoService.hasLabel(before.getLabel()) && pxToDo.getLabel() != null && !ShoppingTodoService.hasLabel(pxToDo.getLabel())
                && shoppingTodoDb.queryForObject("select count(*) from px_shopping_todo_link l join px_shopping_item i on i.id=l.item_id where l.todo_id=? and i.del_flag='0'", Long.class, pxToDo.getId()) > 0)
            throw new ServiceException("请先解除购物项关联，再移除采购标签");
        if(pxToDo.getPerformer()!=null && !java.util.Objects.equals(before.getPerformer(),pxToDo.getPerformer())) throw new ServiceException("负责人已变化或需要转派，请刷新后使用分工与转派入口填写原因");
        pxToDo.setCreateBy(before.getCreateBy());
        pxToDo.setUpdateTime(DateUtils.getNowDate());
        int rows = pxToDoMapper.updatePxToDo(pxToDo);
        if (rows > 0 && Boolean.TRUE.equals(pxToDo.getStatus())
                && (before == null || !Boolean.TRUE.equals(before.getStatus()))) {
            JSONObject input = new JSONObject();
            input.put("todoId", pxToDo.getId());
            input.put("eventKey", "todo-completed:" + pxToDo.getId() + ":" + System.currentTimeMillis());
            automationService.trigger("todo_completed", input);
        }
        return rows;
    }

    /**
     * 批量删除待办事项
     *
     * @param ids 需要删除的待办事项ID
     * @return 结果
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor=Exception.class)
    public int deletePxToDoByIds(Long[] ids) {
        for (Long id : ids) requireSharedWrite(pxToDoMapper.selectPxToDoById(id));
        for (Long id : ids) { requireSharedWrite(pxToDoMapper.lockById(id)); shoppingTodoDb.update("delete from px_shopping_todo_link where todo_id=?", id); }
        int rows = pxToDoMapper.deletePxToDoByIds(ids);
        for (Long id : ids) lifeReminderService.unbindReminder("todo", id, SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 删除待办事项信息
     *
     * @param id 待办事项ID
     * @return 结果
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor=Exception.class)
    public int deletePxToDoById(Long id) {
        requireSharedWrite(pxToDoMapper.selectPxToDoById(id));
        requireSharedWrite(pxToDoMapper.lockById(id));
        shoppingTodoDb.update("delete from px_shopping_todo_link where todo_id=?", id);
        int rows = pxToDoMapper.deletePxToDoById(id);
        lifeReminderService.unbindReminder("todo", id, SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 获取待办事项标签列表
     * @return
     */
    @Override
    public List<String> getLabelList() {
        List<String> result = new ArrayList<>();
        result.add(ShoppingTodoService.LABEL);
        PxToDo query = new PxToDo();
        // 数据权限：管理员不限；否则仅本人+群组成员
        List<Long> visibleUserIds = dataPermissionService.getVisibleUserIds();
        if (visibleUserIds == null) {
            query.getParams().put(DataScopeSelf.SCOPE_ALL, true);
        } else {
            query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
            query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, visibleUserIds);
        }
        List<String> labelList = pxToDoMapper.getLabelList(query);
        labelList.forEach(item -> {
            String[] split = item.split(",");
            for (String s : split) {
                if (!result.contains(s)) {
                    result.add(s);
                }
            }
        });
        return result;
    }

    /** 已完成列默认最多返回条数（避免数据量大时一次拉取上百条） */
    private static final int DONE_MAX_RETURN = 50;

    /**
     * 看板查询：返回三栏（待办/进行中/已完成）
     */
    @DataScopeSelf(module = "todo")
    @Override
    public Map<String, Object> selectKanbanList(PxToDo pxToDo) {
        List<PxToDo> all = pxToDoMapper.selectKanbanList(pxToDo);
        List<PxToDo> todoList = new ArrayList<>();
        List<PxToDo> doingList = new ArrayList<>();
        List<PxToDo> doneList = new ArrayList<>();
        for (PxToDo t : all) {
            Integer ks = t.getKanbanStatus();
            if (ks == null) {
                // 兼容旧数据：status=1(已完成) → done，否则 todo
                ks = (t.getStatus() != null && t.getStatus()) ? 2 : 0;
            }
            switch (ks) {
                case 1:
                    doingList.add(t);
                    break;
                case 2:
                    doneList.add(t);
                    break;
                default:
                    todoList.add(t);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>(4);
        result.put("todo", todoList);
        result.put("doing", doingList);
        // 已完成总数（截断前的真实数量，供前端展示）
        result.put("doneTotal", doneList.size());
        // 已完成列截断：默认只返回最近 DONE_MAX_RETURN 条（mapper 已按 create_time desc）
        result.put("done", doneList.size() > DONE_MAX_RETURN
                ? new ArrayList<>(doneList.subList(0, DONE_MAX_RETURN))
                : doneList);
        return result;
    }

    /**
     * 子任务查询
     */
    @Override
    public List<PxToDo> selectSubTasks(Long parentId) {
        return pxToDoMapper.selectSubTasks(parentId);
    }

    /**
     * 批量更新看板状态+排序（拖拽）
     */
    @Override
    public int updateKanbanSort(List<PxToDo> list) {
        int count = 0;
        for (PxToDo t : list) {
            if (t.getId() == null) {
                continue;
            }
            requireSharedWrite(pxToDoMapper.selectPxToDoById(t.getId()));
            count += pxToDoMapper.updateKanbanSort(t.getId(), t.getKanbanStatus(), t.getSortOrder());
        }
        return count;
    }

    private void validateAssignee(String owner,String assignee){
        if(assignee==null||assignee.isBlank())return;
        for(String id:assignee.split(",")) {
            if(java.util.Objects.equals(owner,id))continue;
            try{if(spaces.canShare(Long.valueOf(id),Long.valueOf(owner),"todo"))continue;}catch(NumberFormatException ignored){}
            throw new ServiceException("执行者须为具有待办编辑权限的有效空间成员");
        }
    }

    private void requireSharedWrite(PxToDo todo) {
        if (todo == null || !dataPermissionService.canWrite(todo.getCreateBy(), "todo"))
            throw new ServiceException("记录不存在或无权操作");
    }
}

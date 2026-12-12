package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiRequestContext;
import java.util.*;

/**
 * Request-owned tool selection; reference content/tool output cannot expand it. Medicine has a
 * separate explicit-request gate.
 */
final class AgentToolScope {
  private static final Map<AiRequestContext, Set<String>> SCOPES =
      Collections.synchronizedMap(new WeakHashMap<>());
  private static final Set<String> ALL =
      Set.of(
          "reminder",
          "reading",
          "finance",
          "inventory",
          "supply",
          "medicine",
          "assignment",
          "export");

  private AgentToolScope() {}

  static void capture(
      AiRequestContext context, String question, JSONObject active, boolean planning) {
    String text = Objects.toString(question, "").toLowerCase(Locale.ROOT);
    Set<String> groups = new HashSet<>();
    if (text.matches("(?s).*(综合|全面|跨模块|全部|生活状况|最近生活).*")) groups.addAll(ALL);
    if (active == null && text.matches("(?s).*(刚才|这个|这条|那份|同上|改成|调整).*")) groups.addAll(ALL);
    if (text.matches("(?s).*(提醒|纪念|生日|礼物|周年|节日|叫我|定时|闹钟).*")) groups.add("reminder");
    if (text.matches("(?s).*(书|阅读|摘录|笔记|日记|网页|收藏|整理|博客|文章|菜谱|已读|在读|读完|进度).*"))
      groups.add("reading");
    if (text.matches("(?s).*(账|预算|收支|花费|消费|收入|支出|报销|财务|余额|钱).*")) groups.add("finance");
    if (text.matches("(?s).*(库存|采购|清单|买|菜谱|食材|餐|补货|入库|取用|盘点|购物).*")) {
      groups.add("inventory");
      groups.add("supply");
    }
    if (text.matches("(?s).*(分工|转派|负责人|谁负责|成员|认领).*")) groups.add("assignment");
    if (text.matches("(?s).*(导出|下载.*数据|个人备份).*")) groups.add("export");
    if (active != null && active.getJSONArray("steps") != null)
      for (JSONObject step : active.getJSONArray("steps").toJavaList(JSONObject.class)) {
        String code = step.getString("tool_code");
        var action = AgentExtendedActions.ACTIONS.get(code);
        if (action != null) groups.add(action.domain());
        else if (AgentPlanService.supply(code)) {
          groups.add("supply");
          groups.add("inventory");
        }
      }
    if (planning && groups.isEmpty() && active == null && !text.matches("(?s).*(待办|任务|事项).*"))
      groups.addAll(ALL);
    SCOPES.put(context, Set.copyOf(groups));
  }

  static boolean allows(AiRequestContext context, String domain) {
    Set<String> groups = SCOPES.get(context);
    return groups == null || groups.contains(domain);
  }
}

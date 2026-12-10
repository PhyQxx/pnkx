package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

/** C09 校验层：V2 协议无环、无错类型、无任意表达式、无预解析 ID。 */
class AgentPlanV2ProtocolTest {

  private JSONObject bookCreate(String stepKey, String title) {
    JSONObject step = new JSONObject(true);
    step.put("stepKey", stepKey);
    step.put("toolCode", "book.create");
    JSONObject input = new JSONObject();
    input.put("title", title);
    step.put("input", input);
    return step;
  }

  private JSONObject excerptCreate(String stepKey, String content, JSONObject refs) {
    JSONObject step = new JSONObject(true);
    step.put("stepKey", stepKey);
    step.put("toolCode", "book.excerpt.create");
    JSONObject input = new JSONObject();
    input.put("content", content);
    step.put("input", input);
    if (refs != null) step.put("refs", refs);
    return step;
  }

  private JSONObject refs(String stepKey) {
    JSONObject ref = new JSONObject();
    ref.put("stepKey", stepKey);
    ref.put("output", "sourceId");
    JSONObject refs = new JSONObject();
    refs.put("bookId", ref);
    return refs;
  }

  private JSONObject plan(JSONObject... steps) {
    JSONObject plan = new JSONObject(true);
    plan.put("schemaVersion", 2);
    plan.put("title", "添加书籍并保存摘录");
    JSONArrayBridge.add(plan, steps);
    return plan;
  }

  /** fastjson 有序数组辅助（避免每处重复构造）。 */
  private static final class JSONArrayBridge {
    static void add(JSONObject plan, JSONObject[] steps) {
      com.alibaba.fastjson.JSONArray array = new com.alibaba.fastjson.JSONArray();
      array.addAll(java.util.Arrays.asList(steps));
      plan.put("steps", array);
    }
  }

  @Test
  void 合法依赖计划通过解析() {
    var parsed = AgentPlanV2Protocol.parse(plan(bookCreate("book-1", "示例书籍"),
        excerptCreate("excerpt-1", "用户明确提供的摘录内容", refs("book-1"))));
    assertEquals(2, parsed.steps().size());
    assertEquals(1, parsed.dependencies().size());
    var dep = parsed.dependencies().get(0);
    assertEquals("excerpt-1", dep.stepKey());
    assertEquals("bookId", dep.fieldName());
    assertEquals("book-1", dep.parentStepKey());
    // refs 已从 input 步骤剥离
    assertNull(parsed.steps().getJSONObject(1).getJSONObject("input").get("bookId"));
    assertEquals("excerpt-1", parsed.steps().getJSONObject(1).getString("stepKey"));
  }

  @Test
  void 协议版本缺失或错误拒绝() {
    var plan = plan(bookCreate("book-1", "书"));
    plan.remove("schemaVersion");
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
    plan.put("schemaVersion", 1);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 重复stepKey拒绝() {
    var plan = plan(bookCreate("book-1", "书一"), bookCreate("book-1", "书二"));
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 自引用拒绝() {
    var step = bookCreate("book-1", "书");
    var plan = plan(step);
    // book.create 没有声明引用输入；手工构造自引用场景验证 link 层
    var excerpt = excerptCreate("excerpt-1", "内容", refs("excerpt-1"));
    var two = plan(bookCreate("book-1", "书"), excerpt);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(two));
    assertNotNull(plan);
  }

  @Test
  void 向后引用拒绝() {
    // excerpt 声明在前、book 在后：引用了未在其之前声明的步骤
    var plan = plan(excerptCreate("excerpt-1", "内容", refs("book-1")),
        bookCreate("book-1", "书"));
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 引用未声明步骤拒绝() {
    var plan = plan(excerptCreate("excerpt-1", "内容", refs("ghost-1")));
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void input与refs同字段冲突拒绝() {
    var excerpt = excerptCreate("excerpt-1", "内容", refs("book-1"));
    excerpt.getJSONObject("input").put("bookId", 123);
    var plan = plan(bookCreate("book-1", "书"), excerpt);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 预解析ID或快照拒绝() {
    var step = bookCreate("book-1", "书");
    step.getJSONObject("input").put("expectedSnapshot", "a".repeat(64));
    var plan = plan(step);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 未注册工具拒绝() {
    JSONObject step = new JSONObject(true);
    step.put("stepKey", "s1");
    step.put("toolCode", "shopping.add");
    step.put("input", new JSONObject());
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan(step)));
  }

  @Test
  void 任意表达式路径拒绝() {
    var excerpt = excerptCreate("excerpt-1", "内容", refs("book-1"));
    JSONObject ref = new JSONObject();
    ref.put("stepKey", "book-1");
    ref.put("output", "sourceId");
    ref.put("expression", "$.steps[0].id");
    JSONObject refs = new JSONObject();
    refs.put("bookId", ref);
    excerpt.put("refs", refs);
    var plan = plan(bookCreate("book-1", "书"), excerpt);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 超过10步拒绝() {
    JSONObject[] steps = new JSONObject[11];
    for (int i = 0; i < 11; i++) steps[i] = bookCreate("book-" + i, "书" + i);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan(steps)));
  }

  @Test
  void 注册表仅允许声明边() {
    // book.create 不产出 bookId；把 excerpt 的引用 output 换成 bookId 应在 link 层拒绝
    var excerpt = excerptCreate("excerpt-1", "内容", refs("book-1"));
    ((JSONObject) excerpt.getJSONObject("refs").get("bookId")).put("output", "bookId");
    var plan = plan(bookCreate("book-1", "书"), excerpt);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
  }

  @Test
  void 缺必填字段拒绝() {
    // content 键缺失（空字符串由执行层校验拦截）
    var excerpt = new JSONObject(true);
    excerpt.put("stepKey", "excerpt-1");
    excerpt.put("toolCode", "book.excerpt.create");
    excerpt.put("input", new JSONObject());
    excerpt.put("refs", refs("book-1"));
    var plan = plan(bookCreate("book-1", "书"), excerpt);
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan));
    var noTitle = bookCreate("book-1", "");
    noTitle.getJSONObject("input").remove("title");
    assertThrows(ServiceException.class, () -> AgentPlanV2Protocol.parse(plan(noTitle)));
  }
}

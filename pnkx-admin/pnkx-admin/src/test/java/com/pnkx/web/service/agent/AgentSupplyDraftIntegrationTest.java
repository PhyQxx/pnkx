package com.pnkx.web.service.agent;

import static com.pnkx.web.service.agent.LifeAssistantAgentTest.auth;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.*;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.*;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import com.pnkx.web.service.operation.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentSupplyDraftIntegrationTest {
  AgentSupplyIntegrationTest fixture;
  JdbcTemplate db;
  OperationPlanService plans;
  AgentPlanService agent;
  SupplyDraftSnapshots snapshots;
  AiFeatureConfigService features;
  AgentPlanTools tools;
  PxShoppingItemMapper itemMapper;
  PxMealPlanMapper mealMapper;

  @BeforeEach
  void setup() throws Exception {
    fixture = new AgentSupplyIntegrationTest();
    fixture.setup();
    db = fixture.db;
    var ds = db.getDataSource();
    var manager = new DataSourceTransactionManager(ds);
    for (String table : List.of("px_ai_plan_context", "px_operation_step", "px_operation_plan", "px_ai_plan_dependency"))
      db.execute("drop table if exists " + table);
    for (String migration :
        List.of(
            "V1.6.8__operation_plans.sql",
            "V1.7.0__operation_recovery.sql",
            "V1.8.2__operation_plan_replacements.sql",
            "V1.9.14__ai_plan_sessions.sql",
            "V1.9.23__ai_plan_dependency.sql"))
      new ResourceDatabasePopulator(
              new FileSystemResource("src/main/resources/db/migration/" + migration))
          .execute(ds);
    var factory = new SqlSessionFactoryBean();
    factory.setDataSource(ds);
    factory.setTypeAliasesPackage("com.pnkx.life.domain.po");
    factory.setMapperLocations(
        new FileSystemResource("../pnkx-life/src/main/resources/mapper/PxShoppingItemMapper.xml"),
        new FileSystemResource("../pnkx-life/src/main/resources/mapper/PxMealPlanMapper.xml"),
        new FileSystemResource("../pnkx-life/src/main/resources/mapper/PxRecipeMapper.xml"),
        new FileSystemResource(
            "../pnkx-life/src/main/resources/mapper/PxRecipeIngredientMapper.xml"));
    var session = new SqlSessionTemplate(factory.getObject());
    itemMapper = session.getMapper(PxShoppingItemMapper.class);
    mealMapper = session.getMapper(PxMealPlanMapper.class);
    IPxShoppingItemService items = mock(IPxShoppingItemService.class);
    when(items.insertPxShoppingItem(any()))
        .thenAnswer(call -> itemMapper.insertPxShoppingItem(call.getArgument(0)));
    IPxMealPlanService meals = mock(IPxMealPlanService.class);
    when(meals.insertPxMealPlan(any()))
        .thenAnswer(call -> mealMapper.insertPxMealPlan(call.getArgument(0)));
    when(meals.selectPxMealPlanById(anyLong()))
        .thenAnswer(call -> mealMapper.selectPxMealPlanById(call.getArgument(0)));
    plans =
        new OperationPlanService(
            db,
            manager,
            mock(IPxToDoService.class),
            meals,
            session.getMapper(PxRecipeMapper.class),
            mock(ShoppingWorkflowService.class),
            mock(DataPermissionService.class));
    ReflectionTestUtils.setField(
        plans, "ingredients", session.getMapper(PxRecipeIngredientMapper.class));
    snapshots = new SupplyDraftSnapshots(db);
    ReflectionTestUtils.setField(plans, "supplySnapshots", snapshots);
    ReflectionTestUtils.setField(
        plans,
        "shoppingCreates",
        new ShoppingCreateTool(db, mock(IPxShoppingListService.class), items));
    agent = new AgentPlanService(db, plans, manager);
    ReflectionTestUtils.setField(agent, "supplySnapshots", snapshots);
    features = mock(AiFeatureConfigService.class);
    when(features.forRequest(any())).thenReturn(settings(true));
    ReflectionTestUtils.setField(agent, "features", features);
    tools = new AgentPlanTools(agent);
    ReflectionTestUtils.setField(tools, "features", features);
    fixture.list(1, "7", "0");
    fixture.list(2, "8", "0");
    fixture.list(3, "7", "1");
    db.update(
        "insert into px_recipe(id,title,create_by,notes)"
            + " values(1,'粥','7','private-recipe'),(2,'私人菜谱','8','private-other')");
    db.update("insert into px_recipe_ingredient(recipe_id,name,quantity) values(1,'米','1杯')");
  }

  AiFeatureConfigService.Settings settings(boolean enabled) {
    return new AiFeatureConfigService.Settings(
        0, true, true, false, true, false, enabled, "", "", "7", "1", 4, 8, 48000, 64, 4);
  }

  @AfterEach
  void cleanup() {
    SecurityContextHolder.clearContext();
  }

  AiRequestContext context() {
    return AiRequestContext.create(
        "7", "supply-session", UUID.randomUUID().toString(), false, Duration.ofSeconds(30));
  }

  JSONObject step(String code, JSONObject input) {
    return new JSONObject().fluentPut("toolCode", code).fluentPut("input", input);
  }

  JSONObject shopping(String name) {
    return step(
        "shopping.add",
        new JSONObject()
            .fluentPut("listId", "1")
            .fluentPut("expectedListSnapshot", snapshots.list(1, "7", false).snapshot())
            .fluentPut(
                "items",
                new JSONArray(
                    List.of(
                        new JSONObject().fluentPut("name", name).fluentPut("quantity", "两盒")))));
  }

  JSONObject meal(boolean recipe) {
    var input =
        new JSONObject()
            .fluentPut("title", "粥")
            .fluentPut("date", "2026-12-10")
            .fluentPut("mealType", 3)
            .fluentPut("servings", 2)
            .fluentPut("notes", "少盐");
    if (recipe) {
      input.put("recipeId", "1");
      input.put("expectedRecipeSnapshot", snapshots.recipe(1, "7", false).snapshot());
    }
    return step("meal.create", input);
  }

  JSONObject body(JSONObject... steps) {
    return new JSONObject()
        .fluentPut("title", "采购和晚餐")
        .fluentPut("steps", new JSONArray(List.of(steps)));
  }

  JSONObject confirm(long revision) {
    return new JSONObject()
        .fluentPut("sessionId", "supply-session")
        .fluentPut("expectedRevision", revision);
  }

  int count(String table) {
    return db.queryForObject("select count(*) from " + table, Integer.class);
  }

  @Test
  void queriedEmptyListAndRecipeExposeOwnedFingerprintsWithoutPrivateFields() {
    var input = fixture.args("listId", "1", "keyword", "", "state", "all");
    var value = fixture.json(fixture.service.shopping(input));
    assertEquals(
        snapshots.list(1, "7", false).snapshot(),
        value.getJSONObject("list").getString("snapshot"));
    assertEquals(1, value.getJSONArray("listCandidates").size());
    assertTrue(value.getJSONArray("items").isEmpty());
    input.put("listId", "2");
    assertFalse(fixture.json(fixture.service.shopping(input)).containsKey("list"));
    var recipe =
        fixture.json(fixture.service.recipes(fixture.args("keyword", "", "recipeId", "1")));
    assertEquals(snapshots.recipe(1, "7", false).snapshot(), recipe.getString("recipeSnapshot"));
    assertFalse(recipe.toJSONString().contains("private-recipe"));
  }

  @Test
  void mixedDraftWritesOnlyAfterConfirmationAndRepeatsDoNotDuplicate() {
    var preview = agent.prepare(body(shopping("牛奶"), meal(true)), context());
    assertEquals(0, count("px_shopping_item"));
    assertEquals(0, count("px_meal_plan"));
    assertEquals(
        "succeeded", agent.confirm(preview.getString("id"), confirm(0), "7").getString("status"));
    ReflectionTestUtils.setField(agent, "features", null);
    assertThrows(Exception.class, () -> agent.prepare(body(meal(false)), context()));
    agent.confirm(preview.getString("id"), confirm(0), "7");
    assertEquals(1, count("px_shopping_item"));
    assertEquals(1, count("px_meal_plan"));
    var row = db.queryForMap("select create_by,servings,recipe_id from px_meal_plan");
    assertEquals("7", row.get("create_by"));
    assertEquals(1L, ((Number) row.get("recipe_id")).longValue());
    assertEquals("两盒", db.queryForObject("select quantity from px_shopping_item", String.class));
    assertEquals(0, count("px_inventory_item"));
  }

  @Test
  void queryChangesAndForeignOrDeletedTargetsCannotCreatePreview() {
    var stale = shopping("牛奶");
    fixture.item(9, 1, "鸡蛋", "needed", "0");
    assertThrows(Exception.class, () -> agent.prepare(body(stale), context()));
    var foreign = shopping("牛奶");
    foreign.getJSONObject("input").put("listId", "2");
    assertThrows(Exception.class, () -> agent.prepare(body(foreign), context()));
    foreign.getJSONObject("input").put("listId", "3");
    assertThrows(Exception.class, () -> agent.prepare(body(foreign), context()));
    var oldRecipe = meal(true);
    db.update("update px_recipe_ingredient set quantity='2杯' where recipe_id=1");
    assertThrows(Exception.class, () -> agent.prepare(body(oldRecipe), context()));
    var foreignRecipe = meal(true);
    foreignRecipe.getJSONObject("input").put("recipeId", "2");
    assertThrows(Exception.class, () -> agent.prepare(body(foreignRecipe), context()));
    assertEquals(0, count("px_operation_plan"));
  }

  @Test
  void editsAfterPreviewFailWithoutWritesAndAllowSafePartialRecovery() {
    var preview = agent.prepare(body(shopping("牛奶"), meal(true)), context());
    db.update("update px_recipe_ingredient set quantity='3杯' where recipe_id=1");
    var result = agent.confirm(preview.getString("id"), confirm(0), "7");
    assertEquals("partially_succeeded", result.getString("status"));
    assertEquals(1, count("px_shopping_item"));
    assertEquals(0, count("px_meal_plan"));
    agent.confirm(preview.getString("id"), confirm(result.getLongValue("revision")), "7");
    assertEquals(1, count("px_shopping_item"));
    assertEquals(0, count("px_meal_plan"));
    var changed = agent.prepare(body(shopping("鸡蛋")), context());
    db.update("update px_shopping_list set name='新名' where id=1");
    assertEquals(
        "failed", agent.confirm(changed.getString("id"), confirm(0), "7").getString("status"));
    assertEquals(1, count("px_shopping_item"));
  }

  @Test
  void pendingDuplicatesAndRepeatedPlanTargetsAreRejectedRatherThanMerged() {
    fixture.item(9, 1, "牛奶", "needed", "0");
    assertThrows(Exception.class, () -> agent.prepare(body(shopping(" 牛奶 ")), context()));
    assertThrows(
        Exception.class, () -> AgentPlanService.normalize(body(shopping("鸡蛋"), shopping("面包"))));
    assertThrows(Exception.class, () -> AgentPlanService.normalize(body(meal(false), meal(false))));
    var injected = shopping("鸡蛋");
    injected.getJSONObject("input").put("createList", true);
    assertThrows(Exception.class, () -> agent.prepare(body(injected), context()));
    assertEquals(1, count("px_shopping_item"));
    assertEquals(0, count("px_operation_plan"));
  }

  @Test
  void replacementRequiresFreshConfirmationAndDoesNotExecuteOldPlan() {
    var ctx = context();
    var old = agent.prepare(body(shopping("牛奶"), meal(false)), ctx);
    var replacement =
        agent.revise(old.getString("id"), 0L, body(shopping("鸡蛋"), meal(false)), context());
    assertEquals("cancelled", plans.get(old.getString("id"), "7").getString("status"));
    assertEquals(0, count("px_shopping_item"));
    assertEquals(
        "cancelled", agent.confirm(old.getString("id"), confirm(0), "7").getString("status"));
    assertEquals(0, count("px_shopping_item"));
    assertEquals(
        "succeeded",
        agent.confirm(replacement.getString("id"), confirm(0), "7").getString("status"));
    assertEquals("鸡蛋", db.queryForObject("select name from px_shopping_item", String.class));
  }

  @Test
  void switchRemovesSchemaAndRejectsDirectDraftButKeepsExistingPlanConfirmable() {
    var preview = agent.prepare(body(meal(false)), context());
    when(features.forRequest(any())).thenReturn(settings(false));
    String schema =
        JSON.toJSONString(
            tools.forRequest(auth(7), context(), null).tools().getFirst().getParameters());
    assertFalse(schema.contains("shopping.add"));
    assertFalse(schema.contains("meal.create"));
    assertThrows(Exception.class, () -> agent.prepare(body(meal(false)), context()));
    var response =
        tools
            .forRequest(auth(7), context(), null)
            .tools()
            .getFirst()
            .callAsync(
                io.agentscope.core.tool.ToolCallParam.builder().input(body(meal(false))).build())
            .block();
    assertEquals(io.agentscope.core.message.ToolResultState.ERROR, response.getState());
    assertEquals(
        "succeeded", agent.confirm(preview.getString("id"), confirm(0), "7").getString("status"));
  }

  @Test
  void invalidNestedFieldsAndNumbersCannotReachExecution() {
    for (Object value : List.of("2", 0, -1, 10000, 1.001)) {
      var bad = meal(false);
      bad.getJSONObject("input").put("servings", value);
      assertThrows(Exception.class, () -> AgentPlanService.normalize(body(bad)));
    }
    var bad = meal(false);
    bad.getJSONObject("input").put("mealType", 1.5);
    assertThrows(Exception.class, () -> AgentPlanService.normalize(body(bad)));
    var input = shopping("牛奶");
    input.getJSONObject("input").getJSONArray("items").getJSONObject(0).put("userId", "8");
    assertThrows(Exception.class, () -> AgentPlanService.normalize(body(input)));
    var missing = meal(true);
    missing.getJSONObject("input").remove("expectedRecipeSnapshot");
    assertThrows(Exception.class, () -> AgentPlanService.normalize(body(missing)));
  }

  @Test
  void actualReactQueriesSourcesThenPreparesMixedDraftWithoutBusinessWrites() throws Exception {
    try (var endpoint = new com.pnkx.ai.AiClientProtocolTest.Endpoint()) {
      endpoint.responses.add(
          toolCall(
              "q1",
              "shopping_query",
              new JSONObject(fixture.args("listId", "1", "keyword", "", "state", "all"))));
      endpoint.responses.add(
          toolCall(
              "q2", "recipe_query", new JSONObject(fixture.args("recipeId", "1", "keyword", ""))));
      endpoint.responses.add(
          toolCall("p1", "prepare_operation_plan", body(shopping("牛奶"), meal(true))));
      endpoint.responses.add(com.pnkx.ai.AiClientProtocolTest.answer("已准备采购和晚餐草稿，请确认。"));
      var runtime =
          new LifeAssistantAgent(com.pnkx.ai.AiClientProtocolTest.client(endpoint), fixture.reads);
      ReflectionTestUtils.setField(runtime, "planTools", tools);
      var reply =
          runtime.plan("规则", List.of(), "查询已有清单和菜谱，安排晚餐并添加牛奶", 1L, context(), auth(7), null);
      assertNotNull(reply.plan());
      assertEquals("awaiting_confirmation", reply.plan().getString("status"));
      assertEquals(2, reply.plan().getJSONArray("steps").size());
      assertEquals(0, count("px_shopping_item"));
      assertEquals(0, count("px_meal_plan"));
      var request = endpoint.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS);
      assertNotNull(request);
      String schema = request.getJSONArray("tools").toJSONString();
      assertTrue(schema.contains("shopping.add"));
      assertTrue(schema.contains("meal.create"));
      assertFalse(schema.contains("\"name\":\"confirm"));
      assertFalse(schema.contains("\"name\":\"execute"));
    }
  }

  @Test
  void listItemsChangedAfterPreviewAndDeletedRecipeCannotWrite() {
    var preview = agent.prepare(body(shopping("牛奶")), context());
    fixture.item(99, 1, "牛奶", "needed", "0");
    assertEquals(
        "failed", agent.confirm(preview.getString("id"), confirm(0), "7").getString("status"));
    assertEquals(1, count("px_shopping_item"));
    var dinner = agent.prepare(body(meal(true)), context());
    db.update("update px_recipe set del_flag='1' where id=1");
    assertEquals(
        "failed", agent.confirm(dinner.getString("id"), confirm(0), "7").getString("status"));
    assertEquals(0, count("px_meal_plan"));
  }

  @Test
  void oversizedSourcesRemainQueryableButCannotGenerateUnboundedDraftFingerprints() {
    var items = new ArrayList<Object[]>();
    for (int i = 1; i <= 1001; i++) items.add(new Object[] {i, 1, "商品" + i});
    db.batchUpdate("insert into px_shopping_item(id,list_id,name) values(?,?,?)", items);
    var value =
        fixture.json(
            fixture.service.shopping(fixture.args("listId", "1", "keyword", "", "state", "all")));
    assertTrue(value.containsKey("draftUnavailable"));
    assertFalse(value.containsKey("list"));
    assertEquals(2, value.getJSONArray("items").size());
    assertThrows(Exception.class, () -> snapshots.list(1, "7", false));
    var parts = new ArrayList<Object[]>();
    for (int i = 0; i < 200; i++) parts.add(new Object[] {1, "食材" + i});
    db.batchUpdate("insert into px_recipe_ingredient(recipe_id,name) values(?,?)", parts);
    var recipe =
        fixture.json(fixture.service.recipes(fixture.args("recipeId", "1", "keyword", "")));
    assertTrue(recipe.containsKey("draftUnavailable"));
    assertFalse(recipe.containsKey("recipeSnapshot"));
    assertThrows(Exception.class, () -> snapshots.recipe(1, "7", false));
  }

  @Test
  void sourceFingerprintsRemainStableAcrossJvmTimezones() {
    db.update(
        "update px_shopping_list set create_time='2026-12-09 00:30:00',update_time='2026-12-09"
            + " 23:30:00' where id=1");
    db.update(
        "update px_recipe set create_time='2026-12-09 00:30:00',update_time='2026-12-09 23:30:00'"
            + " where id=1");
    var original = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
      var list = snapshots.list(1, "7", false).snapshot();
      var recipe = snapshots.recipe(1, "7", false).snapshot();
      TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
      assertEquals(list, snapshots.list(1, "7", false).snapshot());
      assertEquals(recipe, snapshots.recipe(1, "7", false).snapshot());
    } finally {
      TimeZone.setDefault(original);
    }
  }

  private String toolCall(String id, String name, JSONObject args) {
    return com.pnkx.ai.AiClientProtocolTest.delta(
            Map.of(
                "role",
                "assistant",
                "tool_calls",
                List.of(
                    Map.of(
                        "index",
                        0,
                        "id",
                        id,
                        "type",
                        "function",
                        "function",
                        Map.of("name", name, "arguments", args.toJSONString())))),
            "tool_calls")
        + "data: [DONE]\n\n";
  }
}

package com.pnkx.web.service.agent;

import static com.pnkx.web.service.agent.LifeAssistantAgentTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.*;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentSupplyIntegrationTest {
  JdbcTemplate db;
  LifeSupplyQueryService service;
  LifeReadTools reads;

  @BeforeEach
  void setup() throws Exception {
    db =
        new JdbcTemplate(
            new DriverManagerDataSource(
                System.getenv("PNKX_TEST_MYSQL_URL"), "root", "pnkx_local_test_only"));
    for (String table :
        List.of(
            "px_shopping_item",
            "px_shopping_list",
            "px_recipe_ingredient",
            "px_recipe",
            "px_meal_plan",
            "px_inventory_item")) db.execute("drop table if exists " + table);
    // Use the actual versioned CREATE TABLE definitions, excluding unrelated menu/seed DML.
    for (String file :
        List.of("V1.1.8__shopping_meal_recipe.sql", "V1.9.11__family_inventory.sql")) {
      String ddl = Files.readString(Path.of("src/main/resources/db/migration/" + file));
      var matcher =
          Pattern.compile(
                  "CREATE TABLE IF NOT EXISTS"
                      + " [`]?(px_shopping_list|px_shopping_item|px_recipe_ingredient|px_recipe|px_meal_plan|px_inventory_item)[`]?\\s*\\([\\s\\S]*?\\)"
                      + " ENGINE[^;]*;",
                  Pattern.CASE_INSENSITIVE)
              .matcher(ddl);
      while (matcher.find()) db.execute(matcher.group());
    }
    for (String line :
        Files.readAllLines(
            Path.of("src/main/resources/db/migration/V1.6.7__shopping_workflow.sql"))) {
      if (line.startsWith("ALTER TABLE px_meal_plan ")
          || line.startsWith("ALTER TABLE px_recipe ")
          || line.startsWith("ALTER TABLE px_shopping_item ")) db.execute(line);
    }
    new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
            new org.springframework.core.io.FileSystemResource(
                "src/main/resources/db/migration/V1.9.19__explicit_inventory_links.sql"))
        .execute(db.getDataSource());
    db.execute("alter table px_shopping_list add column planned_date date");
    service = new LifeSupplyQueryService(db);
    reads =
        new LifeReadTools(
            mock(GlobalSearchService.class),
            mock(IPxBookkeepingBudgetService.class),
            mock(IPxBookkeepingRecordService.class),
            mock(CalendarAggregateService.class));
    ReflectionTestUtils.setField(reads, "supplyQueries", service);
    SecurityContextHolder.getContext().setAuthentication(auth(7));
  }

  @AfterEach
  void cleanup() {
    SecurityContextHolder.clearContext();
  }

  Map<String, Object> args(Object... pairs) {
    Map<String, Object> m = new HashMap<>();
    m.put("page", 1);
    m.put("pageSize", 2);
    for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
    return m;
  }

  JSONObject json(Object value) {
    return JSON.parseObject(JSON.toJSONString(value));
  }

  void list(long id, String owner, String deleted) {
    db.update(
        "insert into px_shopping_list(id,name,create_by,del_flag) values(?,?,?,?)",
        id,
        "清单" + id,
        owner,
        deleted);
  }

  void item(long id, long list, String name, String state, String deleted) {
    db.update(
        "insert into px_shopping_item(id,list_id,name,fulfillment_state,del_flag,quantity)"
            + " values(?,?,?,?,?,?)",
        id,
        list,
        name,
        state,
        deleted,
        "2盒");
  }

  @Test
  void shoppingScopesThroughListAndFiltersBeforePagingWithoutWriting() {
    list(1, "7", "0");
    list(2, "8", "0");
    list(3, "7", "1");
    for (int i = 1; i < 25; i++) item(i, 1, "不匹配", "needed", "0");
    item(30, 1, "牛奶A", "needed", "0");
    item(31, 1, "牛奶B", "needed", "0");
    item(32, 1, "牛奶C", "needed", "0");
    item(33, 2, "牛奶-private", "needed", "0");
    item(34, 3, "牛奶-deleted-list", "needed", "0");
    item(35, 1, "牛奶-deleted", "needed", "1");
    item(36, 1, "牛奶-bought", "purchased", "0");
    var input = args("listId", "", "keyword", "牛奶", "state", "needed");
    var result = json(service.shopping(input));
    assertTrue(result.getBooleanValue("hasMore"));
    assertEquals(
        List.of(32L, 31L),
        result.getJSONArray("items").stream().map(x -> ((JSONObject) x).getLong("id")).toList());
    input.put("page", 2);
    assertEquals(
        30L, json(service.shopping(input)).getJSONArray("items").getJSONObject(0).getLong("id"));
    input.put("page", 1);
    input.put("listId", "2");
    assertTrue(json(service.shopping(input)).getJSONArray("items").isEmpty());
    assertEquals(31, db.queryForObject("select count(*) from px_shopping_item", Integer.class));
  }

  @Test
  void inventoryUsesExactDecimalUnitsAndShanghaiExpiryBoundaries() {
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
    for (int i = 0; i < 6; i++)
      db.update(
          "insert into"
              + " px_inventory_item(id,name,unit,create_by,current_stock,low_stock_threshold,expiry_date,status,del_flag,remark)"
              + " values(?,?,?,?,?,?,?,?,?,?)",
          i + 1,
          "牛奶" + i,
          "盒",
          i == 4 ? "8" : "7",
          "0.50",
          "1.00",
          today.plusDays(i == 0 ? -1 : i == 1 ? 0 : i == 2 ? 30 : 31),
          i == 5 ? "1" : "0",
          "0",
          "private-remark");
    var input = args("keyword", "牛奶", "category", "", "flag", "soon");
    input.put("pageSize", 20);
    var result = json(service.inventory(input));
    assertEquals(2, result.getJSONArray("items").size());
    assertEquals(
        new java.math.BigDecimal("0.50"),
        result.getJSONArray("items").getJSONObject(0).getBigDecimal("currentStock"));
    assertFalse(result.toJSONString().contains("private-remark"));
    input.put("flag", "expired");
    assertEquals(1, json(service.inventory(input)).getJSONArray("items").size());
    input.put("flag", "low");
    assertEquals(4, json(service.inventory(input)).getJSONArray("items").size());
    assertEquals(
        new java.math.BigDecimal("3.00"),
        db.queryForObject(
            "select sum(current_stock) from px_inventory_item", java.math.BigDecimal.class));
  }

  @Test
  void recipeIngredientsRequireParentOwnerAndExcludeDeletedRows() {
    db.update(
        "insert into px_recipe(id,title,create_by,notes)"
            + " values(1,'牛奶粥','7','private-notes'),(2,'私人菜谱','8','private-other')");
    for (int i = 1; i <= 23; i++)
      db.update(
          "insert into px_recipe_ingredient(id,recipe_id,name,quantity,del_flag)"
              + " values(?,1,?,'1个',?)",
          i,
          "食材" + i,
          i == 1 ? "1" : "0");
    db.update(
        "insert into px_recipe_ingredient(id,recipe_id,name,quantity) values(100,2,'私人配料','1个')");
    var input = args("recipeId", "1", "keyword", "");
    var result = json(service.recipes(input));
    assertEquals(20, result.getJSONArray("ingredients").size());
    assertTrue(result.getBooleanValue("ingredientsHasMore"));
    assertEquals(2L, result.getJSONArray("ingredients").getJSONObject(0).getLong("id"));
    assertFalse(result.toJSONString().contains("private-notes"));
    input.put("recipeId", "2");
    result = json(service.recipes(input));
    assertTrue(result.getJSONArray("items").isEmpty());
    assertFalse(result.containsKey("ingredients"));
  }

  @Test
  void mealsFilterDatesAndNeverExpandForeignRecipes() {
    db.update(
        "insert into px_recipe(id,title,create_by) values(1,'可见菜谱','7'),(2,'private-recipe','8')");
    for (int i = 1; i <= 4; i++)
      db.update(
          "insert into px_meal_plan(id,plan_date,meal_type,title,recipe_id,create_by)"
              + " values(?,'2026-12-09',3,?,?,?)",
          i,
          "晚餐" + i,
          i == 2 ? 2 : 1,
          i == 3 ? "8" : "7");
    db.update(
        "insert into px_meal_plan(id,plan_date,meal_type,title,create_by)"
            + " values(5,'2026-12-10',3,'不在范围','7')");
    var input = args("startDate", "2026-12-09", "endDate", "2026-12-09", "mealType", "3");
    input.put("pageSize", 20);
    var result = json(service.meals(input));
    assertEquals(3, result.getJSONArray("items").size());
    assertFalse(result.toJSONString().contains("private-recipe"));
    var foreign = result.getJSONArray("items").getJSONObject(1);
    assertNull(foreign.get("recipeId"));
    assertFalse(foreign.getBooleanValue("recipeAvailable"));
    input.put("endDate", "2027-12-09");
    assertThrows(IllegalArgumentException.class, () -> service.meals(input));
  }

  @Test
  void toolkitSharesBudgetRestoresIdentityAndDeclinesWrites() {
    var tools = reads.forRequest(auth(7), context("7"), 1);
    assertEquals(8, tools.size()); // four original + four supply tools
    var inventory =
        tools.stream().filter(t -> t.getName().equals("inventory_query")).findFirst().orElseThrow();
    SecurityContextHolder.clearContext();
    var input = args("keyword", "", "category", "", "flag", "all");
    var first = inventory.callAsync(input(input)).block();
    assertNotEquals(io.agentscope.core.message.ToolResultState.ERROR, first.getState());
    assertEquals(
        io.agentscope.core.message.ToolResultState.ERROR,
        inventory.callAsync(input(input)).block().getState());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
    assertTrue(tools.stream().allMatch(io.agentscope.core.tool.AgentTool::isReadOnly));
    var runtime = new LifeAssistantAgent(mock(com.pnkx.ai.AiClient.class), reads);
    ReflectionTestUtils.setField(runtime, "enabled", true);
    ReflectionTestUtils.setField(runtime, "userIds", "7");
    ReflectionTestUtils.setField(runtime, "modelIds", "1");
    assertTrue(runtime.eligible(context("7"), 1L, "shopping_manage", "query"));
    assertFalse(runtime.eligible(context("7"), 1L, "shopping_manage", "claim"));
    assertTrue(runtime.eligible(context("7"), 1L, "family_inventory", "list_expiry"));
    assertFalse(runtime.eligible(context("7"), 1L, "family_inventory", "adjust"));
  }

  @Test
  void reactCombinesInventoryAndRecipesUsingActualReadProjections() throws Exception {
    db.update(
        "insert into px_inventory_item(id,name,unit,create_by,current_stock)"
            + " values(1,'牛奶','盒','7',0.50)");
    db.update("insert into px_recipe(id,title,create_by) values(1,'牛奶粥','7')");
    try (var endpoint = new com.pnkx.ai.AiClientProtocolTest.Endpoint()) {
      var calls =
          List.of(
              Map.of(
                  "index",
                  0,
                  "id",
                  "inv",
                  "type",
                  "function",
                  "function",
                  Map.of(
                      "name",
                      "inventory_query",
                      "arguments",
                      JSON.toJSONString(args("keyword", "牛奶", "category", "", "flag", "all")))),
              Map.of(
                  "index",
                  1,
                  "id",
                  "rec",
                  "type",
                  "function",
                  "function",
                  Map.of(
                      "name",
                      "recipe_query",
                      "arguments",
                      JSON.toJSONString(args("keyword", "牛奶", "recipeId", "")))));
      endpoint.responses.add(
          com.pnkx.ai.AiClientProtocolTest.delta(
                  Map.of("role", "assistant", "tool_calls", calls), "tool_calls")
              + "data: [DONE]\n\n");
      endpoint.responses.add(
          com.pnkx.ai.AiClientProtocolTest.answer("根据库存 #1 和菜谱 #1，可考虑牛奶粥；单位需核对，不自动扣减。"));
      var runtime =
          new LifeAssistantAgent(com.pnkx.ai.AiClientProtocolTest.client(endpoint), reads);
      String answer = runtime.answer("规则", List.of(), "结合冰箱牛奶和菜谱给建议", 1L, context("7"), auth(7));
      assertTrue(answer.contains("不自动扣减"));
      endpoint.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS);
      var second = endpoint.requests.poll(1, java.util.concurrent.TimeUnit.SECONDS);
      String messages = second.getJSONArray("messages").toJSONString();
      assertTrue(messages.contains("currentStock"));
      assertTrue(messages.contains("牛奶粥"));
      assertEquals(
          new java.math.BigDecimal("0.50"),
          db.queryForObject(
              "select current_stock from px_inventory_item where id=1",
              java.math.BigDecimal.class));
    }
  }
}

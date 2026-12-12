package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.*;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentProcurementIntegrationTest {
  AgentDomainIntegrationTest base;
  JdbcTemplate db;
  AgentSupplyCompilationService service;

  @BeforeEach
  void setup() throws Exception {
    base = new AgentDomainIntegrationTest();
    base.setup();
    db = base.db;
    for (String table : List.of("px_operation_preview", "px_shopping_source", "px_shopping_batch"))
      db.execute("drop table if exists " + table);
    var matcher =
        Pattern.compile(
                "CREATE TABLE"
                    + " (px_operation_preview|px_shopping_source|px_shopping_batch)\\s*\\([\\s\\S]*?\\)"
                    + " ENGINE[^;]*;",
                Pattern.CASE_INSENSITIVE)
            .matcher(
                Files.readString(
                    Path.of("src/main/resources/db/migration/V1.6.7__shopping_workflow.sql")));
    while (matcher.find()) db.execute(matcher.group());
    var factory = new SqlSessionFactoryBean();
    factory.setDataSource(db.getDataSource());
    factory.setTypeAliasesPackage("com.pnkx.life.domain.po");
    factory.setMapperLocations(
        java.util.stream.Stream.of(
                "PxShoppingListMapper",
                "PxShoppingItemMapper",
                "PxMealPlanMapper",
                "PxRecipeMapper",
                "PxRecipeIngredientMapper")
            .map(
                name ->
                    new FileSystemResource(
                        "../pnkx-life/src/main/resources/mapper/" + name + ".xml"))
            .toArray(FileSystemResource[]::new));
    var session = new SqlSessionTemplate(factory.getObject());
    var workflow =
        new ShoppingWorkflowService(
            db,
            session.getMapper(PxShoppingListMapper.class),
            session.getMapper(PxShoppingItemMapper.class),
            session.getMapper(PxMealPlanMapper.class),
            session.getMapper(PxRecipeMapper.class),
            session.getMapper(PxRecipeIngredientMapper.class),
            mock(DataPermissionService.class));
    service = new AgentSupplyCompilationService(db, workflow, base.fixture.snapshots, base.sources);
    ReflectionTestUtils.setField(base.actions, "supplyCompilation", service);
    ReflectionTestUtils.setField(base.fixture.plans, "supplyCompilation", service);
    db.update("update px_recipe set servings=1 where id=1");
    db.update(
        "update px_recipe_ingredient set name='鸡蛋',quantity='6个',inventory_item_id=10 where"
            + " recipe_id=1");
    db.update(
        "insert into px_meal_plan(id,title,plan_date,meal_type,recipe_id,servings,create_by)"
            + " values(10,'蛋','2026-12-10',3,1,1,'7')");
  }

  @AfterEach
  void cleanup() {
    base.cleanup();
  }

  JSONObject generation() {
    var preview = service.preview(1, "2026-12-10", "2026-12-10", "7");
    return base.step(
        "shopping.generate",
        new JSONObject()
            .fluentPut("listId", "1")
            .fluentPut("startDate", "2026-12-10")
            .fluentPut("endDate", "2026-12-10")
            .fluentPut("expectedFingerprint", preview.getString("fingerprint")));
  }

  @Test
  void sixNeededFourStockOnePendingSuggestsOneAndConfirmationMergesInsteadOfDuplicating() {
    db.update(
        "insert into px_shopping_item(list_id,name,quantity,inventory_item_id,create_by)"
            + " values(1,'鸡蛋','1个',10,'7')");
    var preview = service.preview(1, "2026-12-10", "2026-12-10", "7");
    var group = preview.getJSONArray("groups").getJSONObject(0);
    assertEquals(0, group.getBigDecimal("suggested").compareTo(new java.math.BigDecimal("1")));
    assertEquals(0, group.getBigDecimal("stockUsed").compareTo(new java.math.BigDecimal("4")));
    var plan = base.fixture.agent.prepare(base.body(generation()), base.fixture.context());
    assertEquals("1个", db.queryForObject("select quantity from px_shopping_item", String.class));
    var result = base.fixture.agent.confirm(plan.getString("id"), base.fixture.confirm(0), "7");
    assertEquals("succeeded", result.getString("status"));
    assertEquals("2个", db.queryForObject("select quantity from px_shopping_item", String.class));
    assertEquals(1, base.fixture.count("px_shopping_item"));
    assertEquals(
        "4.00",
        db.queryForObject("select current_stock from px_inventory_item where id=10", String.class));
    base.fixture.agent.confirm(plan.getString("id"), base.fixture.confirm(0), "7");
    assertEquals("2个", db.queryForObject("select quantity from px_shopping_item", String.class));
  }

  @Test
  void explicitLinksAndCompatibleUnitsAreRequiredAndExpiredStockDoesNotDeduct() {
    db.update("update px_recipe_ingredient set inventory_item_id=null where recipe_id=1");
    assertEquals(
        "6",
        service
            .preview(1, "2026-12-10", "2026-12-10", "7")
            .getJSONArray("groups")
            .getJSONObject(0)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
    db.update("update px_recipe_ingredient set inventory_item_id=10 where recipe_id=1");
    db.update("update px_inventory_item set unit='盒' where id=10");
    assertEquals(
        "6",
        service
            .preview(1, "2026-12-10", "2026-12-10", "7")
            .getJSONArray("groups")
            .getJSONObject(0)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
    db.update("update px_inventory_item set unit='个',expiry_date='2000-01-01' where id=10");
    assertEquals(
        "6",
        service
            .preview(1, "2026-12-10", "2026-12-10", "7")
            .getJSONArray("groups")
            .getJSONObject(0)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
  }

  @Test
  void inventoryPendingOrRecipeChangesAfterPreviewBlockWrites() {
    var plan = base.fixture.agent.prepare(base.body(generation()), base.fixture.context());
    db.update("update px_inventory_item set current_stock=3 where id=10");
    assertEquals(
        "failed",
        base.fixture
            .agent
            .confirm(plan.getString("id"), base.fixture.confirm(0), "7")
            .getString("status"));
    assertEquals(0, base.fixture.count("px_shopping_item"));
    var stale = generation();
    db.update("update px_recipe_ingredient set quantity='7个' where recipe_id=1");
    assertThrows(
        Exception.class,
        () -> base.fixture.agent.prepare(base.body(stale), base.fixture.context()));
  }

  @Test
  void allocationUsesSharedStockOnceInMealOrderAndConvertsWithinDimension() {
    db.update("update px_recipe_ingredient set quantity='3个' where recipe_id=1");
    db.update(
        "insert into px_meal_plan(id,title,plan_date,meal_type,recipe_id,servings,create_by)"
            + " values(11,'早饭','2026-12-10',1,1,1,'7')");
    var group =
        service.preview(1, "2026-12-10", "2026-12-10", "7").getJSONArray("groups").getJSONObject(0);
    assertEquals("2", group.getBigDecimal("suggested").stripTrailingZeros().toPlainString());
    db.update("delete from px_meal_plan where id=11");
    db.update("update px_inventory_item set unit='kg',current_stock=0.5 where id=10");
    db.update("update px_recipe_ingredient set quantity='750g' where recipe_id=1");
    assertEquals(
        "250",
        service
            .preview(1, "2026-12-10", "2026-12-10", "7")
            .getJSONArray("groups")
            .getJSONObject(0)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
  }

  @Test
  void replenishmentChecksPendingAcrossOwnListsAndConcurrentDraftsDoNotDoubleAdd()
      throws Exception {
    var preview = service.replenish(10, 1, "7", false);
    var input =
        new JSONObject()
            .fluentPut("itemId", "10")
            .fluentPut("expectedSnapshot", preview.getString("snapshot"))
            .fluentPut("listId", "1")
            .fluentPut("expectedListSnapshot", preview.getString("listSnapshot"));
    var first =
        base.fixture.agent.prepare(
            base.body(base.step("replenishment.add", input)), base.fixture.context());
    var second =
        base.fixture.agent.prepare(
            base.body(base.step("replenishment.add", input)), base.fixture.context());
    var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var tasks =
          List.of(first, second).stream()
              .map(
                  plan ->
                      workers.submit(
                          () ->
                              base.fixture
                                  .agent
                                  .confirm(plan.getString("id"), base.fixture.confirm(0), "7")
                                  .getString("status")))
              .toList();
      var states = new ArrayList<String>();
      for (var task : tasks) states.add(task.get(10, java.util.concurrent.TimeUnit.SECONDS));
      assertEquals(1, states.stream().filter("succeeded"::equals).count());
    } finally {
      workers.shutdownNow();
    }
    assertEquals(1, base.fixture.count("px_shopping_item"));
    assertEquals(
        "0",
        service
            .replenish(10, 1, "7", false)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
    base.fixture.fixture.list(4, "7", "0");
    assertEquals(
        "0",
        service
            .replenish(10, 4, "7", false)
            .getBigDecimal("suggested")
            .stripTrailingZeros()
            .toPlainString());
  }
}

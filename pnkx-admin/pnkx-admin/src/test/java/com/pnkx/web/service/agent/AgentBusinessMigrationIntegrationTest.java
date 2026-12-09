package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pnkx.life.domain.po.*;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.impl.PxRecipeServiceImpl;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;

@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentBusinessMigrationIntegrationTest {
  AgentDomainIntegrationTest base;
  JdbcTemplate db;
  PxRecipeServiceImpl recipes;

  @BeforeEach
  void setup() throws Exception {
    base = new AgentDomainIntegrationTest();
    base.setup();
    db = base.db;
    var factory = new SqlSessionFactoryBean();
    factory.setDataSource(db.getDataSource());
    factory.setTypeAliasesPackage("com.pnkx.life.domain.po");
    factory.setMapperLocations(
        new FileSystemResource("../pnkx-life/src/main/resources/mapper/PxRecipeMapper.xml"),
        new FileSystemResource(
            "../pnkx-life/src/main/resources/mapper/PxRecipeIngredientMapper.xml"));
    var session = new SqlSessionTemplate(factory.getObject());
    recipes = new PxRecipeServiceImpl();
    ReflectionTestUtils.setField(recipes, "db", db);
    ReflectionTestUtils.setField(
        recipes, "pxRecipeMapper", session.getMapper(PxRecipeMapper.class));
    ReflectionTestUtils.setField(
        recipes, "pxRecipeIngredientMapper", session.getMapper(PxRecipeIngredientMapper.class));
  }

  @AfterEach
  void cleanup() {
    base.cleanup();
  }

  void migrate(String name) {
    new ResourceDatabasePopulator(new FileSystemResource("src/main/resources/db/migration/" + name))
        .execute(db.getDataSource());
  }

  @Test
  void configurationCapacityPreservesValuesAndBookPlanKeysPreserveUniqueIndex() {
    db.execute("alter table sys_config modify column config_value varchar(500)");
    db.update("insert into sys_config(config_key,config_value) values('preserve','原有值')");
    migrate("V1.9.17__ai_business_feature_capacity.sql");
    assertEquals(
        "原有值",
        db.queryForObject(
            "select config_value from sys_config where config_key='preserve'", String.class));
    db.update("update sys_config set config_value=? where config_key='preserve'", "X".repeat(1500));
    assertEquals(
        1500,
        db.queryForObject(
            "select char_length(config_value) from sys_config where config_key='preserve'",
            Integer.class));
    db.execute("alter table px_book modify column client_uuid varchar(36)");
    db.execute("create unique index uk_book_client_uuid on px_book(client_uuid)");
    migrate("V1.9.20__book_plan_idempotency_key.sql");
    String key = "plan:" + UUID.randomUUID() + ":10";
    db.update("insert into px_book(title,create_by,client_uuid) values('计划书','7',?)", key);
    assertThrows(
        Exception.class,
        () ->
            db.update("insert into px_book(title,create_by,client_uuid) values('重复','7',?)", key));
  }

  @Test
  void explicitLinkMigrationDoesNotInferAssociationsOrChangeQuantities() {
    db.execute("drop index idx_shopping_inventory on px_shopping_item");
    db.execute("alter table px_shopping_item drop column inventory_item_id");
    db.execute("alter table px_recipe_ingredient drop column inventory_item_id");
    db.update(
        "insert into px_shopping_item(list_id,name,quantity,create_by) values(1,'鸡蛋','2个','7')");
    migrate("V1.9.19__explicit_inventory_links.sql");
    assertNull(db.queryForObject("select inventory_item_id from px_shopping_item", Long.class));
    assertEquals("2个", db.queryForObject("select quantity from px_shopping_item", String.class));
    assertNull(db.queryForObject("select inventory_item_id from px_recipe_ingredient", Long.class));
    assertEquals(
        "4.00",
        db.queryForObject("select current_stock from px_inventory_item where id=10", String.class));
  }

  @Test
  void legacyClientsCannotEraseLinksAndExplicitClearRemainsAvailable() throws Exception {
    db.update("update px_recipe_ingredient set inventory_item_id=10 where recipe_id=1");
    var json = new ObjectMapper();
    var old =
        json.readValue(
            "{\"id\":1,\"title\":\"新标题\",\"ingredients\":[{\"name\":\"米\",\"quantity\":\"1杯\"}]}",
            PxRecipe.class);
    assertThrows(Exception.class, () -> recipes.updatePxRecipe(old));
    assertEquals(
        10L,
        db.queryForObject(
            "select inventory_item_id from px_recipe_ingredient where recipe_id=1", Long.class));
    var clear =
        json.readValue(
            "{\"id\":1,\"title\":\"新标题\",\"ingredients\":[{\"name\":\"米\",\"quantity\":\"1杯\",\"inventoryItemId\":null}]}",
            PxRecipe.class);
    recipes.updatePxRecipe(clear);
    assertNull(
        db.queryForObject(
            "select inventory_item_id from px_recipe_ingredient where recipe_id=1", Long.class));
  }

  @Test
  void foreignInventoryLinksAreRejectedBeforeRecipeChangesAndLongIdsStayExact() throws Exception {
    db.update("insert into px_inventory_item(id,name,create_by) values(20,'私人库存','8')");
    var json = new ObjectMapper();
    var recipe =
        json.readValue(
            "{\"id\":1,\"title\":\"不应保存\",\"ingredients\":[{\"name\":\"米\",\"quantity\":\"1杯\",\"inventoryItemId\":\"20\"}]}",
            PxRecipe.class);
    assertThrows(Exception.class, () -> recipes.updatePxRecipe(recipe));
    assertEquals("粥", db.queryForObject("select title from px_recipe where id=1", String.class));
    var ingredient = new PxRecipeIngredient();
    ingredient.setInventoryItemId(9007199254740993L);
    assertTrue(
        json.writeValueAsString(ingredient).contains("\"inventoryItemId\":\"9007199254740993\""));
    assertFalse(json.writeValueAsString(ingredient).contains("Specified"));
  }
}

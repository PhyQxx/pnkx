package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.*;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.*;
import com.pnkx.web.service.operation.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class AgentDomainIntegrationTest {
  AgentSupplyDraftIntegrationTest fixture;
  AgentDomainSources sources;
  AgentExtendedActions actions;
  PersonalExportService exports;
  JdbcTemplate db;
  AiFeatureConfigService features;

  @BeforeEach
  void setup() throws Exception {
    fixture = new AgentSupplyDraftIntegrationTest();
    fixture.setup();
    db = fixture.db;
    var finance = new AgentFinanceIntegrationTest();
    finance.setup();
    for (String table :
        List.of(
            "px_reminder_event",
            "px_life_notification",
            "px_life_reminder",
            "px_book_chapter",
            "px_book",
            "px_book_excerpt",
            "px_gift_idea",
            "px_web_article",
            "px_medicine",
            "px_commemoration_day",
            "px_personal_export",
            "px_note",
            "px_diary")) db.execute("drop table if exists " + table);
    for (String file :
        List.of(
            "V1.1.1__reminder_engine.sql",
            "V1.2.9__my_book_store.sql",
            "V1.9.10__book_excerpt.sql",
            "V1.9.12__gift_idea.sql",
            "V1.5.9__web_article.sql",
            "V1.9.6__medicine_cabinet.sql")) {
      String ddl = Files.readString(Path.of("src/main/resources/db/migration/" + file));
      var matcher =
          Pattern.compile(
                  "CREATE TABLE IF NOT EXISTS"
                      + " [`]?(px_life_reminder|px_life_notification|px_book|px_book_chapter|px_book_excerpt|px_gift_idea|px_web_article|px_medicine)[`]?\\s*\\([\\s\\S]*?\\)"
                      + " ENGINE[^;]*;",
                  Pattern.CASE_INSENSITIVE)
              .matcher(ddl);
      while (matcher.find()) db.execute(matcher.group());
    }
    new ResourceDatabasePopulator(
            new FileSystemResource("src/main/resources/db/migration/V1.6.6__reminder_events.sql"))
        .execute(db.getDataSource());
    db.execute("alter table px_web_article add column url_hash char(32)");
    db.execute(
        "alter table px_book add column client_uuid varchar(64),add column last_read_chapter_id"
            + " bigint,add column last_read_time datetime,add column target_finish_date date");
    db.execute("alter table px_life_reminder add column stage varchar(32) default 'custom'");
    new ResourceDatabasePopulator(
            new FileSystemResource("src/main/resources/db/migration/V1.9.9__reminder_repeat.sql"))
        .execute(db.getDataSource());
    new ResourceDatabasePopulator(
            new FileSystemResource("src/main/resources/db/migration/V1.9.18__personal_export.sql"))
        .execute(db.getDataSource());
    db.execute(
        "create table px_commemoration_day(id bigint auto_increment primary key,name"
            + " varchar(128),date date,`repeat` boolean,del_flag boolean default false,create_by"
            + " varchar(64),create_time datetime,client_uuid varchar(64))");
    db.execute(
        "create table px_note(id bigint auto_increment primary key,title varchar(255),content"
            + " text,create_by varchar(64),del_flag int default 0,create_time datetime)");
    db.execute(
        "create table px_diary(id bigint auto_increment primary key,content text,date date,mood"
            + " varchar(100),create_by varchar(64),del_flag int default 0,create_time datetime)");
    sources = new AgentDomainSources(db);
    exports = new PersonalExportService(db);
    var env =
        new MockEnvironment()
            .withProperty("ai.agent.read-only.enabled", "true")
            .withProperty("ai.agent.planning.enabled", "true")
            .withProperty("ai.agent.supply-query.enabled", "true")
            .withProperty("ai.agent.finance-query.enabled", "true");
    features =
        new AiFeatureConfigService(
            db,
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(
                db.getDataSource()),
            env,
            mock(com.pnkx.ai.mapper.PxAiModelConfigMapper.class));
    db.execute("drop table if exists sys_config");
    db.execute(
        "create table sys_config(config_id bigint auto_increment primary key,config_key"
            + " varchar(100),config_value longtext)");
    actions = new AgentExtendedActions();
    ReflectionTestUtils.setField(actions, "sources", sources);
    ReflectionTestUtils.setField(actions, "features", features);
    ReflectionTestUtils.setField(actions, "exports", exports);
    ReflectionTestUtils.setField(fixture.agent, "extended", actions);
    ReflectionTestUtils.setField(fixture.agent, "features", features);
    ReflectionTestUtils.setField(fixture.plans, "extendedActions", actions);
    ReflectionTestUtils.setField(fixture.plans, "personalExports", exports);
    seed();
  }

  void seed() {
    db.update(
        "insert into px_book(id,title,create_by,description)"
            + " values(10,'本人的书','7','PRIVATE-DESCRIPTION'),(20,'他人的书','8','PRIVATE-OTHER')");
    db.update(
        "insert into px_book_chapter(id,book_id,chapter_name,create_by)"
            + " values(1,10,'第一章','7'),(2,20,'他人的章','8')");
    db.update(
        "insert into px_book_excerpt(id,book_id,content,create_by)"
            + " values(1,10,?,'7'),(2,20,'他人摘录','8'),(3,20,'越权父书','7')",
        "摘录".repeat(300));
    db.update(
        "insert into px_gift_idea(id,name,occurrence_date,create_by)"
            + " values(1,'本人礼物','2026-12-10','7'),(2,'私人礼物','2026-12-10','8')");
    db.update(
        "insert into px_commemoration_day(id,name,date,`repeat`,create_by)"
            + " values(1,'跨年','2020-01-01',1,'7'),(2,'闰日','2020-02-29',1,'7'),(3,'私人纪念日','2020-01-01',1,'8')");
    db.update(
        "insert into px_life_reminder(id,source_type,source_id,user_id,remind_time,title,create_by)"
            + " values(1,'custom',0,'7','2030-01-01','本人提醒','7'),(2,'custom',0,'8','2030-01-01','私人提醒','8'),(3,'todo',1,'7','2030-01-01','关联提醒','7')");
    db.update(
        "insert into px_web_article(id,url,url_hash,title,content_text,fetch_status,create_by)"
            + " values(1,'https://example.invalid/a','abc','本人网页',?,'1','7'),(2,'https://example.invalid/b','xyz','他人网页','私人正文','1','8')",
        "正文".repeat(4000));
    db.update(
        "insert into px_medicine(id,name,unit,current_stock,expiry_date,create_by)"
            + " values(1,'本人药品','盒',2,'2030-01-01','7'),(2,'私人药品','瓶',3,'2030-01-01','8')");
    db.update(
        "insert into px_inventory_item(id,name,unit,current_stock,low_stock_threshold,create_by)"
            + " values(10,'鸡蛋','个',4,6,'7')");
  }

  @AfterEach
  void cleanup() {
    fixture.cleanup();
  }

  Map<String, Object> query(String id) {
    return new HashMap<>(
        Map.of(
            "id",
            id,
            "parentId",
            "",
            "keyword",
            "",
            "state",
            "all",
            "startDate",
            "",
            "endDate",
            "",
            "page",
            1,
            "pageSize",
            20));
  }

  JSONObject first(String kind, String id) {
    return sources.query(kind, query(id), "7").getJSONArray("items").getJSONObject(0);
  }

  JSONObject step(String code, JSONObject input) {
    return fixture.step(code, input);
  }

  JSONObject body(JSONObject... steps) {
    return fixture.body(steps);
  }

  JSONObject target(String kind, String id, String field) {
    return new JSONObject()
        .fluentPut(field, id)
        .fluentPut("expectedSnapshot", first(kind, id).getString("snapshot"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"reminder", "gift", "book", "chapter", "excerpt", "web", "medicine"})
  void queriesAreOwnerScopedAndBindOnlyFreshTargets(String kind) {
    String id = kind.equals("book") ? "10" : "1";
    var result = first(kind, id);
    assertEquals(id, result.getString("id"));
    assertEquals(64, result.getString("snapshot").length());
    String foreign = kind.equals("book") ? "20" : "2";
    assertTrue(sources.query(kind, query(foreign), "7").getJSONArray("items").isEmpty());
    var binding = sources.binding(kind, id, result.getString("snapshot"), "7");
    sources.check(binding, "7", false);
    assertThrows(ServiceException.class, () -> sources.check(binding, "8", false));
    assertThrows(ServiceException.class, () -> sources.binding(kind, id, "0".repeat(64), "7"));
  }

  @Test
  void dateFilteringUsesOccurrenceBeforeLimitWithCrossYearAndLeapRules() {
    var q = query("");
    q.put("startDate", "2026-12-15");
    q.put("endDate", "2027-01-02");
    var rows = sources.query("commemoration", q, "7").getJSONArray("items");
    assertEquals(1, rows.size());
    assertEquals("2027-01-01", rows.getJSONObject(0).getString("occurrenceDate"));
    q.put("startDate", "2027-02-28");
    q.put("endDate", "2027-02-28");
    assertEquals(
        "2027-02-28",
        sources
            .query("commemoration", q, "7")
            .getJSONArray("items")
            .getJSONObject(0)
            .getString("occurrenceDate"));
  }

  @Test
  void reminderRulesEventsAndChannelReceiptsAreSeparatedAndRecipientScoped() {
    db.update(
        "insert into"
            + " px_reminder_event(id,reminder_id,user_id,occurrence_at,source_type,source_id,title)"
            + " values(1,1,'7','2026-12-09','custom',0,'规则事件'),(2,1,'8','2026-12-09','custom',0,'他人事件')");
    db.update(
        "insert into"
            + " px_life_notification(event_id,reminder_id,user_id,channel,source_type,source_id,title,content,send_time,status)"
            + " values(1,1,'7','email','custom',0,'标题','PRIVATE-BODY',now(),'1'),(2,1,'8','email','custom',0,'他人标题','OTHER',now(),'0')");
    var result = sources.query("reminder", query("1"), "7");
    assertEquals(1, result.getJSONArray("events").size());
    assertEquals(1, result.getJSONArray("deliveries").size());
    assertFalse(result.toJSONString().contains("PRIVATE-BODY"));
    assertFalse(result.toJSONString().contains("OTHER"));
    assertEquals("1", result.getJSONArray("deliveries").getJSONObject(0).getString("status"));
    assertEquals(
        "open", db.queryForObject("select state from px_reminder_event where id=1", String.class));
  }

  @Test
  void bodyProjectionHasLimitsAndParentOwnershipIsRechecked() {
    assertEquals(6000, first("web", "1").getString("content_text").length());
    assertTrue(first("web", "1").getBooleanValue("truncated"));
    assertTrue(sources.query("excerpt", query("3"), "7").getJSONArray("items").isEmpty());
    assertEquals(1, sources.query("reminder", query(""), "7").getJSONArray("items").size());
    assertFalse(first("medicine", "1").containsKey("owner_user_id"));
    assertFalse(first("medicine", "1").containsKey("remark"));
    db.update("update px_book set del_flag='1' where id=10");
    assertTrue(sources.query("chapter", query("1"), "7").getJSONArray("items").isEmpty());
  }

  @Test
  void reminderToggleAndDeleteUseActualDomainValidationAndStaleSourcesCannotExecute()
      throws Exception {
    var mapper = mock(PxLifeReminderMapper.class);
    var service = mock(IPxLifeReminderService.class);
    when(service.updatePxLifeReminder(any()))
        .thenAnswer(
            call -> {
              var value = (com.pnkx.life.domain.po.PxLifeReminder) call.getArgument(0);
              return db.update(
                  "update px_life_reminder set enabled=? where id=?",
                  value.getEnabled(),
                  value.getId());
            });
    when(service.deletePxLifeReminderById(anyLong()))
        .thenAnswer(
            call ->
                db.update(
                    "update px_life_reminder set del_flag=1 where id=?",
                    (Long) call.getArgument(0)));
    ReflectionTestUtils.setField(
        fixture.plans, "reminderMutations", new ReminderMutationTool(db, service, mapper));
    var input = target("reminder", "1", "reminderId").fluentPut("enabled", false);
    var plan = fixture.agent.prepare(body(step("reminder.toggle", input)), fixture.context());
    assertTrue(db.queryForObject("select enabled from px_life_reminder where id=1", Boolean.class));
    assertEquals(
        "succeeded",
        fixture.agent.confirm(plan.getString("id"), fixture.confirm(0), "7").getString("status"));
    var remove =
        fixture.agent.prepare(
            body(step("reminder.delete", target("reminder", "1", "reminderId"))),
            fixture.context());
    db.update("update px_life_reminder set title='变化' where id=1");
    assertEquals(
        "failed",
        fixture.agent.confirm(remove.getString("id"), fixture.confirm(0), "7").getString("status"));
    assertEquals(
        "0", db.queryForObject("select del_flag from px_life_reminder where id=1", String.class));
  }

  @Test
  void fullCatalogRejectsHiddenFieldsWrongTypesAndMixedDestructivePlans() {
    for (var entry : AgentExtendedActions.ACTIONS.entrySet()) {
      var input = new JSONObject().fluentPut("ownerId", "8");
      assertThrows(Exception.class, () -> AgentExtendedActions.normalize(entry.getKey(), input));
    }
    assertThrows(
        Exception.class,
        () ->
            AgentPlanService.normalize(
                body(
                    step("reminder.delete", target("reminder", "1", "reminderId")),
                    fixture.meal(false))));
    var invalid = target("reminder", "1", "reminderId").fluentPut("enabled", "false");
    assertThrows(
        Exception.class, () -> AgentPlanService.normalize(body(step("reminder.toggle", invalid))));
  }

  @Test
  void exportIsOnlyGeneratedAfterConfirmationAndDownloadRechecksOwnershipAndExpiry() {
    db.update(
        "insert into px_note(title,content,create_by,create_time)"
            + " values('本人的笔记','内容','7','2026-12-09'),('他人的笔记','私人','8','2026-12-09')");
    JSONObject input =
        JSON.parseObject(
            "{\"scopes\":[\"note\"],\"format\":\"json\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-10\"}");
    var plan = fixture.agent.prepare(body(step("personal.export", input)), fixture.context());
    assertEquals(0, fixture.count("px_personal_export"));
    var result = fixture.agent.confirm(plan.getString("id"), fixture.confirm(0), "7");
    assertEquals("succeeded", result.getString("status"));
    var receipt =
        JSON.parseObject(result.getJSONArray("steps").getJSONObject(0).getString("result_json"));
    String id = receipt.getString("sourceId");
    assertFalse(receipt.containsKey("payload"));
    String data =
        new String(exports.download(id, "7").bytes(), java.nio.charset.StandardCharsets.UTF_8);
    assertTrue(data.contains("本人的笔记"));
    assertFalse(data.contains("私人"));
    assertThrows(Exception.class, () -> exports.download(id, "8"));
    fixture.agent.confirm(plan.getString("id"), fixture.confirm(0), "7");
    assertEquals(1, fixture.count("px_personal_export"));
    db.update("update px_note set create_by='8' where title='本人的笔记'");
    assertThrows(Exception.class, () -> exports.download(id, "7"));
    db.update("update px_personal_export set expires_at=date_sub(now(),interval 1 minute)");
    assertThrows(Exception.class, () -> exports.download(id, "7"));
    exports.purgeExpired();
    assertEquals(0, fixture.count("px_personal_export"));
  }

  @Test
  void actualReactQueriesBookThenPreparesCrossDomainDraftWithoutBusinessWrites() throws Exception {
    var reads = fixture.fixture.reads;
    ReflectionTestUtils.setField(reads, "features", features);
    ReflectionTestUtils.setField(reads, "domainSources", sources);
    ReflectionTestUtils.setField(
        fixture.plans,
        "bookMutations",
        new BookMutationTool(
            db,
            mock(IPxBookService.class),
            mock(IPxBookExcerptService.class),
            mock(PxBookMapper.class)));
    ReflectionTestUtils.setField(
        fixture.plans,
        "reminderMutations",
        new ReminderMutationTool(
            db, mock(IPxLifeReminderService.class), mock(PxLifeReminderMapper.class)));
    var plans = new AgentPlanTools(fixture.agent);
    ReflectionTestUtils.setField(plans, "features", features);
    try (var endpoint = new com.pnkx.ai.AiClientProtocolTest.Endpoint()) {
      endpoint.responses.add(toolCall("q", "reading_query", new JSONObject(query("10"))));
      var body =
          body(
              step("book.update", target("book", "10", "bookId").fluentPut("status", "finished")),
              step(
                  "reminder.create",
                  JSON.parseObject("{\"title\":\"阅读提醒\",\"remindTime\":\"2030-01-01 08:00:00\"}")));
      endpoint.responses.add(toolCall("p", "prepare_operation_plan", body));
      endpoint.responses.add(com.pnkx.ai.AiClientProtocolTest.answer("已准备阅读和提醒草稿，请确认。"));
      var runtime =
          new LifeAssistantAgent(com.pnkx.ai.AiClientProtocolTest.client(endpoint), reads);
      ReflectionTestUtils.setField(runtime, "planTools", plans);
      var reply =
          runtime.plan(
              "规则",
              List.of(),
              "查询这本书，准备更新状态并创建提醒的草稿",
              1L,
              fixture.context(),
              LifeAssistantAgentTest.auth(7),
              null);
      assertNotNull(reply.plan());
      assertEquals(2, reply.plan().getJSONArray("steps").size());
      assertEquals("awaiting_confirmation", reply.plan().getString("status"));
      assertEquals(
          "reading", db.queryForObject("select status from px_book where id=10", String.class));
      assertEquals(3, fixture.count("px_life_reminder"));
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

  @Test
  void genericSearchCannotBypassMedicationScope() {
    var reads = fixture.fixture.reads;
    var search =
        (com.pnkx.web.service.search.GlobalSearchService)
            ReflectionTestUtils.getField(reads, "search");
    when(search.search(anyString(), any(), any(), any(), any()))
        .thenReturn(
            List.of(
                new JSONObject()
                    .fluentPut("type", "medicine")
                    .fluentPut("id", 9)
                    .fluentPut("title", "HIDDEN-MEDICINE"),
                new JSONObject()
                    .fluentPut("type", "note")
                    .fluentPut("id", 1)
                    .fluentPut("title", "普通笔记")));
    var tool = reads.forRequest(LifeAssistantAgentTest.auth(7), fixture.context(), 8).getFirst();
    var response =
        tool.callAsync(
                io.agentscope.core.tool.ToolCallParam.builder()
                    .input(Map.of("keyword", "合成", "type", ""))
                    .build())
            .block();
    String text =
        ((io.agentscope.core.message.TextBlock) response.getOutput().getFirst()).getText();
    assertTrue(text.contains("普通笔记"));
    assertFalse(text.contains("HIDDEN-MEDICINE"));
    assertEquals(
        io.agentscope.core.message.ToolResultState.ERROR,
        tool.callAsync(
                io.agentscope.core.tool.ToolCallParam.builder()
                    .input(Map.of("keyword", "合成", "type", "medicine"))
                    .build())
            .block()
            .getState());
  }

  @Test
  void csvExportPreservesQuotedTextAndRejectsUnknownOrExcessiveScopes() {
    db.update(
        "insert into px_note(title,content,create_by,create_time)"
            + " values('CSV标题',?,'7','2026-12-09')",
        "包含逗号,和\"引号\"\n换行");
    var input =
        JSON.parseObject(
            "{\"scopes\":[\"note\"],\"format\":\"csv\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-10\"}");
    var result = exports.create(input, "csv-test", "7");
    String csv =
        new String(
            exports.download(result.getString("sourceId"), "7").bytes(),
            java.nio.charset.StandardCharsets.UTF_8);
    assertTrue(csv.startsWith("\ufeffscope,id,data_json\r\n"));
    assertTrue(csv.contains("CSV标题"));
    assertTrue(csv.contains("\"\""));
    input.put("scopes", new JSONArray(List.of("px_ai_model_config")));
    assertThrows(Exception.class, () -> exports.validate(input));
    input.put("scopes", new JSONArray(List.of("note", "note")));
    assertThrows(Exception.class, () -> exports.validate(input));
    assertEquals(1, fixture.count("px_personal_export"));
  }

  @Test
  void oversizedExportIsRejectedBeforeAnArtifactIsSaved() {
    var values = new ArrayList<Object[]>();
    for (int i = 0; i < 5001; i++) values.add(new Object[] {"笔记" + i, "正文", "7", "2026-12-09"});
    db.batchUpdate(
        "insert into px_note(title,content,create_by,create_time) values(?,?,?,?)", values);
    var input =
        JSON.parseObject(
            "{\"scopes\":[\"note\"],\"format\":\"json\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-10\"}");
    assertThrows(Exception.class, () -> exports.create(input, "too-many", "7"));
    assertEquals(0, fixture.count("px_personal_export"));
  }

  @Test
  void medicationToolsRequireCurrentExplicitQuestionAndFeatureFlagsRemoveSchemas() {
    var reads = fixture.fixture.reads;
    ReflectionTestUtils.setField(reads, "features", features);
    ReflectionTestUtils.setField(reads, "domainSources", sources);
    var ctx = fixture.context();
    String initial = JSON.toJSONString(reads.forRequest(LifeAssistantAgentTest.auth(7), ctx, 8));
    assertFalse(initial.contains("medicine_inventory_query"));
    reads.captureSensitiveScope(ctx, "查一下药箱库存和效期");
    assertTrue(
        reads.forRequest(LifeAssistantAgentTest.auth(7), ctx, 8).stream()
            .anyMatch(tool -> tool.getName().equals("medicine_inventory_query")));
    reads.captureSensitiveScope(ctx, "聊聊周末");
    assertFalse(
        reads.forRequest(LifeAssistantAgentTest.auth(7), ctx, 8).stream()
            .anyMatch(tool -> tool.getName().equals("medicine_inventory_query")));
    db.update(
        "insert into sys_config(config_key,config_value) values(?,?)",
        AiFeatureConfigService.KEY,
        "{\"extendedQueries\":\"\",\"extendedPlanning\":\"\"}");
    assertFalse(features.queryEnabled(fixture.context(), "reading"));
    assertFalse(actions.enabled("reminder.create", fixture.context()));
  }
}

package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.*;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.*;
import com.pnkx.life.mapper.*;
import com.pnkx.life.service.*;
import com.pnkx.web.service.operation.*;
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
class AgentMutationIntegrationTest {
  AgentDomainIntegrationTest base;
  JdbcTemplate db;
  SqlSessionTemplate session;
  com.pnkx.blog.service.IPxArticleService articles;

  @BeforeEach
  void setup() throws Exception {
    base = new AgentDomainIntegrationTest();
    base.setup();
    db = base.db;
    db.execute("drop table if exists px_bookkeeping_budget");
    String ddl =
        Files.readString(Path.of("src/main/resources/db/migration/V1.4.7__bookkeeping_budget.sql"));
    var match =
        Pattern.compile(
                "CREATE TABLE IF NOT EXISTS `px_bookkeeping_budget`[\\s\\S]*?ENGINE[^;]*;",
                Pattern.CASE_INSENSITIVE)
            .matcher(ddl);
    assertTrue(match.find());
    db.execute(match.group());
    var factory = new SqlSessionFactoryBean();
    factory.setDataSource(db.getDataSource());
    factory.setTypeAliasesPackage("com.pnkx.life.domain.po");
    factory.setMapperLocations(
        java.util.stream.Stream.of(
                "PxBookMapper",
                "PxBookExcerptMapper",
                "PxLifeReminderMapper",
                "PxGiftIdeaMapper",
                "PxRecipeMapper",
                "PxRecipeIngredientMapper")
            .map(
                name ->
                    new FileSystemResource(
                        "../pnkx-life/src/main/resources/mapper/" + name + ".xml"))
            .toArray(FileSystemResource[]::new));
    session = new SqlSessionTemplate(factory.getObject());
    var books = mock(IPxBookService.class);
    var bookMapper = session.getMapper(PxBookMapper.class);
    var excerpts = mock(IPxBookExcerptService.class);
    var excerptMapper = session.getMapper(PxBookExcerptMapper.class);
    when(books.insertBook(any())).thenAnswer(call -> bookMapper.insertBook(call.getArgument(0)));
    when(books.updateBook(any())).thenAnswer(call -> bookMapper.updateBook(call.getArgument(0)));
    when(books.updateReadingProgress(anyLong(), anyString()))
        .thenAnswer(
            call -> bookMapper.updateReadingProgress(call.getArgument(0), call.getArgument(1)));
    when(books.selectBookById(anyLong(), anyString()))
        .thenAnswer(call -> bookMapper.selectBookById(call.getArgument(0), call.getArgument(1)));
    when(excerpts.insertExcerpt(any()))
        .thenAnswer(call -> excerptMapper.insertExcerpt(call.getArgument(0)));
    var bookTool = new BookMutationTool(db, books, excerpts, bookMapper);
    ReflectionTestUtils.setField(base.fixture.plans, "bookMutations", bookTool);
    var reminders = mock(IPxLifeReminderService.class);
    var reminderMapper = session.getMapper(PxLifeReminderMapper.class);
    when(reminders.insertPxLifeReminder(any()))
        .thenAnswer(call -> reminderMapper.insertPxLifeReminder(call.getArgument(0)));
    ReflectionTestUtils.setField(
        base.fixture.plans,
        "reminderMutations",
        new ReminderMutationTool(db, reminders, reminderMapper));
    var permissions = mock(DataPermissionService.class);
    when(permissions.canWrite(eq("7"), anyString())).thenReturn(true);
    var gifts = mock(IPxGiftIdeaService.class);
    var giftMapper = session.getMapper(PxGiftIdeaMapper.class);
    when(gifts.insertPxGiftIdea(any()))
        .thenAnswer(call -> giftMapper.insertPxGiftIdea(call.getArgument(0)));
    when(gifts.updateStatus(anyLong(), anyString(), any(), anyString()))
        .thenAnswer(
            call ->
                db.update(
                    "update px_gift_idea set status=?,bookkeeping_record_id=? where id=? and"
                        + " create_by=?",
                    call.getArgument(1),
                    call.getArgument(2),
                    call.getArgument(0),
                    call.getArgument(3)));
    ReflectionTestUtils.setField(
        base.fixture.plans, "giftMutations", new GiftIdeaMutationTool(db, gifts, permissions));
    var budgets = mock(IPxBookkeepingBudgetService.class);
    when(budgets.saveBudget(any()))
        .thenAnswer(
            call -> {
              PxBookkeepingBudget value = call.getArgument(0);
              var rows =
                  db.queryForList(
                      "select id from px_bookkeeping_budget where month=? and type_id=? and"
                          + " create_by=? and del_flag=0",
                      value.getMonth(),
                      value.getTypeId(),
                      value.getCreateBy());
              if (rows.isEmpty()) {
                db.update(
                    "insert into px_bookkeeping_budget(month,type_id,amount,create_by)"
                        + " values(?,?,?,?)",
                    value.getMonth(),
                    value.getTypeId(),
                    value.getAmount(),
                    value.getCreateBy());
                value.setId(
                    db.queryForObject("select max(id) from px_bookkeeping_budget", Long.class));
                return 1;
              }
              value.setId(((Number) rows.getFirst().get("id")).longValue());
              return db.update(
                  "update px_bookkeeping_budget set amount=? where id=?",
                  value.getAmount(),
                  value.getId());
            });
    when(budgets.deleteBudget(anyLong()))
        .thenAnswer(
            call ->
                db.update(
                    "update px_bookkeeping_budget set del_flag=1 where id=?",
                    (Long) call.getArgument(0)));
    ReflectionTestUtils.setField(
        base.fixture.plans, "budgetMutations", new BudgetMutationTool(db, budgets, permissions));
    var records = mock(IPxBookkeepingRecordService.class);
    when(records.insertPxBookkeepingRecord(any()))
        .thenAnswer(
            call -> {
              PxBookkeepingRecord value = call.getArgument(0);
              int n =
                  db.update(
                      "insert into"
                          + " px_bookkeeping_record(type,account,money,pay_time,remark,create_by)"
                          + " values(?,?,?,?,?,?)",
                      value.getType(),
                      value.getAccount(),
                      value.getMoney(),
                      value.getPayTime(),
                      value.getRemark(),
                      "7");
              value.setId(
                  db.queryForObject("select max(id) from px_bookkeeping_record", Long.class));
              return n;
            });
    when(records.updatePxBookkeepingRecord(any()))
        .thenAnswer(
            call -> {
              PxBookkeepingRecord value = call.getArgument(0);
              return db.update(
                  "update px_bookkeeping_record set"
                      + " money=coalesce(?,money),remark=coalesce(?,remark) where id=?",
                  value.getMoney(),
                  value.getRemark(),
                  value.getId());
            });
    when(records.deletePxBookkeepingRecordById(anyLong()))
        .thenAnswer(
            call ->
                db.update(
                    "update px_bookkeeping_record set del_flag=1 where id=?",
                    (Long) call.getArgument(0)));
    var bookkeeping = new BookkeepingCreateTool(db, records);
    ReflectionTestUtils.setField(base.fixture.plans, "bookkeepingCreates", bookkeeping);
    ReflectionTestUtils.setField(base.actions, "bookkeeping", bookkeeping);
    ReflectionTestUtils.setField(
        base.fixture.plans, "bookkeepingMutations", new BookkeepingMutationTool(db, records));
  }

  void wireContent() {
    var notes = mock(IPxNoteService.class);
    var diaries = mock(IPxDiaryService.class);
    var days = mock(IPxCommemorationDayService.class);
    var books = mock(IPxBookService.class);
    when(books.selectBookById(anyLong(), anyString()))
        .thenAnswer(
            call ->
                session
                    .getMapper(PxBookMapper.class)
                    .selectBookById(call.getArgument(0), call.getArgument(1)));
    when(notes.insertPxNote(any()))
        .thenAnswer(
            call -> {
              PxNote value = call.getArgument(0);
              db.update(
                  "insert into px_note(title,content,create_by) values(?,?,?)",
                  value.getTitle(),
                  value.getContent(),
                  value.getCreateBy());
              value.setId(db.queryForObject("select max(id) from px_note", Long.class));
              return value;
            });
    when(notes.selectPxNoteById(anyLong()))
        .thenAnswer(
            call -> {
              var rows =
                  db.queryForList(
                      "select * from px_note where id=? and del_flag=0",
                      (Long) call.getArgument(0));
              if (rows.isEmpty()) return null;
              var row = rows.getFirst();
              var value = new PxNote();
              value.setId(((Number) row.get("id")).longValue());
              value.setTitle((String) row.get("title"));
              value.setContent((String) row.get("content"));
              value.setCreateBy((String) row.get("create_by"));
              return value;
            });
    when(diaries.insertPxDiary(any()))
        .thenAnswer(
            call -> {
              PxDiary value = call.getArgument(0);
              db.update(
                  "insert into px_diary(content,date,mood,create_by) values(?,?,?,?)",
                  value.getContent(),
                  value.getDate(),
                  value.getMood(),
                  value.getCreateBy());
              value.setId(db.queryForObject("select max(id) from px_diary", Long.class));
              return 1;
            });
    when(days.insertPxCommemorationDay(any()))
        .thenAnswer(
            call -> {
              PxCommemorationDay value = call.getArgument(0);
              db.update(
                  "insert into px_commemoration_day(name,date,`repeat`,create_by) values(?,?,?,?)",
                  value.getName(),
                  value.getDate(),
                  value.getRepeat(),
                  value.getCreateBy());
              value.setId(
                  db.queryForObject("select max(id) from px_commemoration_day", Long.class));
              return 1;
            });
    var local = new LocalCreateTools(db, notes, diaries, days);
    var recipes = new com.pnkx.life.service.impl.PxRecipeServiceImpl();
    ReflectionTestUtils.setField(recipes, "db", db);
    ReflectionTestUtils.setField(
        recipes, "pxRecipeMapper", session.getMapper(PxRecipeMapper.class));
    ReflectionTestUtils.setField(
        recipes, "pxRecipeIngredientMapper", session.getMapper(PxRecipeIngredientMapper.class));
    ReflectionTestUtils.setField(local, "recipes", recipes);
    ReflectionTestUtils.setField(base.fixture.plans, "localCreates", local);
    var web =
        new WebToContentTool(
            db,
            local,
            new BookMutationTool(
                db,
                books,
                mock(IPxBookExcerptService.class),
                session.getMapper(PxBookMapper.class)));
    ReflectionTestUtils.setField(base.fixture.plans, "webConversions", web);
    articles = mock(com.pnkx.blog.service.IPxArticleService.class);
    when(articles.insertPxArticle(any())).thenReturn(41);
    var content = new ContentPublishTool(db, books, notes, diaries, articles);
    ReflectionTestUtils.setField(base.fixture.plans, "contentPublishes", content);
    ReflectionTestUtils.setField(base.actions, "content", content);
  }

  @Test
  void recipeAndCommemorationCreationUseExistingExecutorsAndConfirmOnly() {
    wireContent();
    var recipe =
        input(
            "{\"title\":\"合成菜谱\",\"notes\":\"合成步骤\",\"servings\":2,\"ingredients\":[{\"name\":\"鸡蛋\",\"quantity\":\"2个\"}]}");
    var plan = prepare("recipe.create", recipe);
    assertEquals(2, base.fixture.count("px_recipe"));
    execute(plan);
    assertEquals(3, base.fixture.count("px_recipe"));
    execute(
        prepare(
            "commemoration.create",
            input("{\"name\":\"合成纪念日\",\"date\":\"2026-12-10\",\"repeat\":true}")));
    assertEquals(
        1,
        db.queryForObject(
            "select count(*) from px_commemoration_day where name='合成纪念日' and create_by='7'",
            Integer.class));
  }

  @Test
  void webConversionAndPrivateBlogDraftBindOriginalContentAndNeverPublish() {
    wireContent();
    var web =
        base.target("web", "1", "articleId")
            .fluentPut("action", "to_note")
            .fluentPut(
                "payload",
                new JSONObject().fluentPut("title", "网页笔记").fluentPut("content", "已选正文摘要"));
    execute(prepare("web_to_content.convert", web));
    assertEquals(
        1, db.queryForObject("select count(*) from px_note where title='网页笔记'", Integer.class));
    long noteId = db.queryForObject("select id from px_note where title='网页笔记'", Long.class);
    var publish =
        base.target("note", Long.toString(noteId), "sourceId")
            .fluentPut("action", "note_to_article")
            .fluentPut("title", "私有草稿")
            .fluentPut("content", "整理后的文本");
    execute(prepare("content.publish", publish));
    var capture = org.mockito.ArgumentCaptor.forClass(com.pnkx.blog.domain.vo.PxArticleVo.class);
    verify(articles).insertPxArticle(capture.capture());
    assertEquals("0", capture.getValue().getOpen());
    assertEquals("0", capture.getValue().getState());
    var stale = prepare("web_to_content.convert", web);
    db.update("update px_web_article set content_text='新抓取内容' where id=1");
    assertEquals(
        "failed",
        base.fixture
            .agent
            .confirm(stale.getString("id"), base.fixture.confirm(0), "7")
            .getString("status"));
  }

  @Test
  void disablingDomainAlsoBlocksGraphicalRevisionAndMoneyCannotSilentlyRound() {
    var book = prepare("book.create", input("{\"title\":\"待编辑的书\"}"));
    db.update(
        "insert into sys_config(config_key,config_value) values(?,?)",
        AiFeatureConfigService.KEY,
        "{\"extendedPlanning\":\"\"}");
    assertThrows(
        Exception.class,
        () ->
            base.fixture.agent.reviseFields(
                book.getString("id"),
                new JSONObject()
                    .fluentPut("sessionId", "supply-session")
                    .fluentPut("expectedRevision", 0)
                    .fluentPut("fields", new JSONObject().fluentPut("title", "新标题")),
                "7"));
    var tool = new BookkeepingCreateTool(db, mock(IPxBookkeepingRecordService.class));
    assertThrows(Exception.class, () -> tool.validate(input("{\"money\":\"1.234\"}"), "7", false));
  }

  @Test
  void inventoryDraftsCreateThenUseAndAdjustWithConcurrentSourceRechecks() throws Exception {
    var items = mock(IPxInventoryService.class);
    var flows = mock(IPxInventoryFlowService.class);
    var permissions = mock(DataPermissionService.class);
    when(permissions.canWrite(eq("7"), anyString())).thenReturn(true);
    when(items.selectOwnedItems("7"))
        .thenAnswer(
            call ->
                db.query(
                    "select id,name,unit,status,current_stock from px_inventory_item where"
                        + " create_by='7' and del_flag=0",
                    (rs, n) -> {
                      var row = new PxInventoryItem();
                      row.setId(rs.getLong("id"));
                      row.setName(rs.getString("name"));
                      row.setUnit(rs.getString("unit"));
                      row.setStatus(rs.getString("status"));
                      row.setCurrentStock(rs.getBigDecimal("current_stock"));
                      return row;
                    }));
    when(items.insertPxInventoryItem(any()))
        .thenAnswer(
            call -> {
              PxInventoryItem value = call.getArgument(0);
              db.update(
                  "insert into"
                      + " px_inventory_item(name,unit,create_by,current_stock,low_stock_threshold)"
                      + " values(?,?,?,0,?)",
                  value.getName(),
                  value.getUnit(),
                  value.getCreateBy(),
                  value.getLowStockThreshold());
              value.setId(db.queryForObject("select max(id) from px_inventory_item", Long.class));
              return 1;
            });
    var writes = new java.util.concurrent.atomic.AtomicInteger();
    when(flows.insertPxInventoryFlow(any()))
        .thenAnswer(
            call -> {
              PxInventoryFlow value = call.getArgument(0);
              writes.incrementAndGet();
              if (value.getType().equals("adjust"))
                db.update(
                    "update px_inventory_item set current_stock=? where id=?",
                    value.getQuantity(),
                    value.getItemId());
              else
                db.update(
                    "update px_inventory_item set current_stock=current_stock+? where id=?",
                    value.getQuantity(),
                    value.getItemId());
              return db.queryForObject(
                  "select current_stock from px_inventory_item where id=?",
                  java.math.BigDecimal.class,
                  value.getItemId());
            });
    ReflectionTestUtils.setField(
        base.fixture.plans,
        "inventoryMutations",
        new InventoryMutationTool(db, items, flows, permissions));
    var create =
        prepare("inventory.add", input("{\"name\":\"新库存\",\"unit\":\"盒\",\"quantity\":2}"));
    assertEquals(1, base.fixture.count("px_inventory_item"));
    execute(create);
    assertEquals(2, base.fixture.count("px_inventory_item"));
    var take = base.target("inventory", "10", "itemId").fluentPut("quantity", 3);
    var first = prepare("inventory.use", take);
    var second = prepare("inventory.use", take);
    var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var futures =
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
      int successes = 0;
      for (var future : futures)
        if (future.get(10, java.util.concurrent.TimeUnit.SECONDS).equals("succeeded")) successes++;
      assertEquals(1, successes);
    } finally {
      workers.shutdownNow();
    }
    assertEquals(
        "1.00",
        db.queryForObject("select current_stock from px_inventory_item where id=10", String.class));
    assertEquals(2, writes.get());
    execute(
        prepare(
            "inventory.adjust",
            base.target("inventory", "10", "itemId").fluentPut("targetQuantity", 5)));
    assertEquals(
        "5.00",
        db.queryForObject("select current_stock from px_inventory_item where id=10", String.class));
  }

  @Test
  void sourceInvalidationBetweenStepsIsRejectedBeforeCreatingAnyPlan() {
    db.update(
        "insert into px_bookkeeping_record(id,type,account,money,pay_time,create_by)"
            + " values(1,101,1,10,'2026-12-01','7')");
    var update =
        base.step(
            "bookkeeping.update",
            base.target("record", "1", "recordId")
                .fluentPut("changes", new JSONObject().fluentPut("money", "12.00")));
    var gift =
        base.step(
            "gift.idea.status",
            base.target("gift", "1", "ideaId")
                .fluentPut("status", "purchased")
                .fluentPut("bookkeepingRecordId", "1")
                .fluentPut("recordSnapshot", base.first("record", "1").getString("snapshot")));
    assertThrows(
        Exception.class,
        () -> base.fixture.agent.prepare(base.body(update, gift), base.fixture.context()));
    assertEquals(0, base.fixture.count("px_operation_plan"));
  }

  @AfterEach
  void cleanup() {
    base.cleanup();
  }

  JSONObject input(String text) {
    return JSON.parseObject(text);
  }

  JSONObject prepare(String code, JSONObject input) {
    return base.fixture.agent.prepare(base.body(base.step(code, input)), base.fixture.context());
  }

  JSONObject execute(JSONObject plan) {
    var result = base.fixture.agent.confirm(plan.getString("id"), base.fixture.confirm(0), "7");
    assertEquals("succeeded", result.getString("status"), result.toJSONString());
    return result;
  }

  @Test
  void createsBookUpdatesProgressAndSavesExcerptThroughActualMappers() {
    var newBook = prepare("book.create", input("{\"title\":\"新书\",\"author\":\"作者\"}"));
    assertEquals(2, base.fixture.count("px_book"));
    execute(newBook);
    assertEquals(3, base.fixture.count("px_book"));
    execute(
        prepare(
            "book.update", base.target("book", "10", "bookId").fluentPut("status", "finished")));
    assertEquals(
        "finished", db.queryForObject("select status from px_book where id=10", String.class));
    execute(
        prepare(
            "book.progress",
            base.target("book", "10", "bookId")
                .fluentPut("chapterId", "1")
                .fluentPut("chapterSnapshot", base.first("chapter", "1").getString("snapshot"))));
    assertEquals(
        1L, db.queryForObject("select last_read_chapter_id from px_book where id=10", Long.class));
    execute(
        prepare(
            "book.excerpt.create",
            base.target("book", "10", "bookId")
                .fluentPut("content", "选中的摘录")
                .fluentPut("chapterRef", "第一章")));
    assertEquals(
        1,
        db.queryForObject(
            "select count(*) from px_book_excerpt where content='选中的摘录' and create_by='7'",
            Integer.class));
  }

  @Test
  void reminderCreateNormalizesScheduleAndOnlyExecutesOnce() {
    var plan =
        prepare(
            "reminder.create",
            input(
                "{\"title\":\"晨间提醒\",\"remindTime\":\"2030-01-01"
                    + " 08:00:00\",\"repeatType\":\"daily\",\"repeatInterval\":1}"));
    assertEquals(3, base.fixture.count("px_life_reminder"));
    execute(plan);
    execute(plan);
    assertEquals(
        1,
        db.queryForObject(
            "select count(*) from px_life_reminder where title='晨间提醒' and user_id='7' and"
                + " repeat_type='daily'",
            Integer.class));
  }

  @Test
  void giftCreationAndStatusRespectOwnershipSnapshotAndForwardTransitions() {
    var create =
        prepare(
            "gift.idea.create",
            input(
                "{\"name\":\"合成礼物\",\"occurrenceDate\":\"2030-01-01\",\"budgetAmount\":\"25.50\"}"));
    execute(create);
    var status =
        prepare(
            "gift.idea.status",
            base.target("gift", "1", "ideaId").fluentPut("status", "purchased"));
    execute(status);
    assertEquals(
        "purchased", db.queryForObject("select status from px_gift_idea where id=1", String.class));
    assertThrows(
        Exception.class,
        () ->
            prepare(
                "gift.idea.status",
                base.target("gift", "1", "ideaId").fluentPut("status", "decided")));
  }

  @Test
  void bookkeepingRequiresRealCategoryAccountAndFreshRecordThenUpdatesAndDeletes() {
    var create =
        input(
            "{\"money\":\"10.25\",\"type\":\"1\",\"typeId\":\"101\",\"accountId\":\"1\",\"payTime\":\"2026-12-01"
                + " 12:00:00\"}");
    create.put("typeSnapshot", base.first("category", "101").getString("snapshot"));
    create.put("accountSnapshot", base.first("account", "1").getString("snapshot"));
    execute(prepare("bookkeeping.create", create));
    long id = db.queryForObject("select max(id) from px_bookkeeping_record", Long.class);
    var change =
        base.target("record", Long.toString(id), "recordId")
            .fluentPut("changes", new JSONObject().fluentPut("money", "12.30"));
    execute(prepare("bookkeeping.update", change));
    assertEquals(
        "12.30",
        db.queryForObject("select money from px_bookkeeping_record where id=?", String.class, id));
    execute(prepare("bookkeeping.delete", base.target("record", Long.toString(id), "recordId")));
    assertEquals(
        1,
        db.queryForObject(
            "select del_flag from px_bookkeeping_record where id=?", Integer.class, id));
  }

  @Test
  void concurrentBudgetConfirmationsRecheckAmountAfterLockInsteadOfOverwriting() throws Exception {
    execute(
        prepare(
            "budget.set",
            input(
                "{\"month\":\"2026-12\",\"typeId\":\"0\",\"amount\":\"50.00\",\"expectedAmount\":\"\"}")));
    var first =
        prepare(
            "budget.set",
            input(
                "{\"month\":\"2026-12\",\"typeId\":\"0\",\"amount\":\"100.00\",\"expectedAmount\":\"50.00\"}"));
    var second =
        prepare(
            "budget.set",
            input(
                "{\"month\":\"2026-12\",\"typeId\":\"0\",\"amount\":\"200.00\",\"expectedAmount\":\"50.00\"}"));
    var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var futures =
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
      int successes = 0;
      for (var future : futures)
        if (future.get(10, java.util.concurrent.TimeUnit.SECONDS).equals("succeeded")) successes++;
      assertEquals(1, successes);
    } finally {
      workers.shutdownNow();
    }
    assertEquals(1, base.fixture.count("px_bookkeeping_budget"));
    long id = db.queryForObject("select id from px_bookkeeping_budget", Long.class);
    execute(prepare("budget.delete", base.target("budget", Long.toString(id), "budgetId")));
  }
}

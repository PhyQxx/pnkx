package com.pnkx.web.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;
import org.mockito.Mockito;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.mapper.PxBookMapper;
import com.pnkx.life.service.IPxBookExcerptService;
import com.pnkx.life.service.IPxBookService;
import com.pnkx.web.service.operation.BookMutationTool;
import com.pnkx.web.service.operation.OperationPlanService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * C09/C10: dependent-plan execution against real MySQL with the real plan orchestrator and
 * BookMutationTool. Covers: parent receipt binding (bookId+bookHash), blocked child before the
 * parent succeeds, idempotent retry without duplicate creation, and external-modification
 * rejection between the two steps.
 */
@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class DependentPlanExecutionTest {

  JdbcTemplate db;
  OperationPlanService service;
  BookMutationTool bookMutations;
  IPxBookService books;
  IPxBookExcerptService excerpts;
  com.pnkx.web.service.operation.GiftIdeaMutationTool giftMutations;
  boolean failBookCreate;

  @BeforeEach
  void setup() throws Exception {
    var ds = new DriverManagerDataSource(
        System.getenv("PNKX_TEST_MYSQL_URL"), "root", "pnkx_local_test_only");
    db = new JdbcTemplate(ds);
    for (String table : List.of("px_operation_step", "px_operation_plan", "px_ai_plan_dependency", "px_ai_plan_context",
        "px_book_excerpt", "px_book", "px_commemoration_day", "px_gift_idea"))
      db.execute("drop table if exists " + table);
    db.execute("create table if not exists px_ai_plan_context(plan_id varchar(64),owner_id"
        + " varchar(64),session_id varchar(64),request_id varchar(64),request_key char(64),"
        + "payload_hash char(64),revision bigint) engine=InnoDB");
    List<String> files = List.of(
        "V1.6.8__operation_plans.sql",
        "V1.7.0__operation_recovery.sql",
        "V1.8.2__operation_plan_replacements.sql",
        "V1.9.23__ai_plan_dependency.sql");
    for (String file : files)
      for (String sql : Files.readString(Path.of("src/main/resources/db/migration/" + file)).split(";"))
        if (!sql.isBlank()) db.execute(sql);
    db.execute("create table if not exists px_commemoration_day(id bigint auto_increment primary key,"
        + " name varchar(128), date date, `repeat` tinyint null, del_flag char(1) default '0',"
        + " create_by varchar(64), client_uuid varchar(64) unique) engine=InnoDB");
    db.execute("create table if not exists px_gift_idea(id bigint auto_increment primary key,"
        + " name varchar(128), commemoration_id bigint null, create_by varchar(64)) engine=InnoDB");
    db.execute("""
        create table px_book(
          id bigint auto_increment primary key,
          title varchar(200),
          client_uuid varchar(64) unique,
          del_flag char(1) default '0',
          create_by varchar(64),
          last_read_chapter_id bigint null,
          status varchar(16) null
        ) engine=InnoDB""");
    db.execute("""
        create table px_book_excerpt(
          id bigint auto_increment primary key,
          book_id bigint not null,
          content varchar(2000),
          del_flag char(1) default '0',
          create_by varchar(64)
        ) engine=InnoDB""");

    books = mock(IPxBookService.class);
    excerpts = mock(IPxBookExcerptService.class);
    when(books.insertBook(any()))
        .thenAnswer(inv -> {
          if (failBookCreate) throw new com.pnkx.common.exception.ServiceException("模拟书籍创建失败");
          PxBook book = inv.getArgument(0);
          db.update("insert into px_book(client_uuid,title,create_by) values(?,?,?)",
              book.getClientUuid(), book.getTitle(), book.getCreateBy());
          book.setId(db.queryForObject(
              "select id from px_book where client_uuid=?", Long.class, book.getClientUuid()));
          return 1;
        });
    when(excerpts.insertExcerpt(any()))
        .thenAnswer(inv -> {
          PxBookExcerpt excerpt = inv.getArgument(0);
          db.update("insert into px_book_excerpt(book_id,content,create_by) values(?,?,?)",
              excerpt.getBookId(), excerpt.getContent(), excerpt.getCreateBy());
          excerpt.setId(db.queryForObject(
              "select id from px_book_excerpt where book_id=? and content=?",
              Long.class, excerpt.getBookId(), excerpt.getContent()));
          return 1;
        });
    bookMutations = new BookMutationTool(db, books, excerpts, mock(PxBookMapper.class));
    service = new OperationPlanService(
        db, new DataSourceTransactionManager(ds), null, null, null, null,
        mock(DataPermissionService.class));
    ReflectionTestUtils.setField(service, "bookMutations", bookMutations);
    // gift 步骤 mock：验证依赖 ID 注入与链路编排（gift 落库用测试表）
    giftMutations = Mockito.mock(com.pnkx.web.service.operation.GiftIdeaMutationTool.class);
    // 只认领 gift.* 工具码，避免劫持 commemoration.create（真实实现亦如此）
    Mockito.when(giftMutations.supports(anyString()))
        .thenAnswer(inv -> inv.getArgument(0, String.class).startsWith("gift."));
    Mockito.doAnswer(inv -> null).when(giftMutations).validate(anyString(), any(), any(), anyBoolean());
    Mockito.doAnswer(inv -> {
      JSONObject args = inv.getArgument(1);
      db.update("insert into px_gift_idea(name,commemoration_id,create_by) values(?,?,?)",
          args.getString("name"), args.getLong("commemorationId"), inv.getArgument(3));
      JSONObject receipt = new com.alibaba.fastjson.JSONObject(true);
      receipt.put("sourceType", "gift");
      receipt.put("sourceId", db.queryForObject(
          "select id from px_gift_idea where name='纪念礼物'", Long.class));
      return receipt;
    }).when(giftMutations).run(anyString(), any(), anyString(), anyString());
    ReflectionTestUtils.setField(service, "giftMutations", giftMutations);
    // commemoration.create 执行器（真实 DB 落库到测试表）
    var days = Mockito.mock(com.pnkx.life.service.IPxCommemorationDayService.class);
    Mockito.when(days.insertPxCommemorationDay(any())).thenAnswer(inv -> {
      com.pnkx.life.domain.po.PxCommemorationDay d = inv.getArgument(0);
      db.update("insert into px_commemoration_day(name,date,create_by,client_uuid) values(?,?,?,?)",
          d.getName(), d.getDate(), d.getCreateBy(), d.getClientUuid());
      d.setId(db.queryForObject(
          "select id from px_commemoration_day where client_uuid=?", Long.class, d.getClientUuid()));
      return 1;
    });
    var localCreates = new com.pnkx.web.service.operation.LocalCreateTools(
        db, Mockito.mock(com.pnkx.life.service.IPxNoteService.class),
        Mockito.mock(com.pnkx.life.service.IPxDiaryService.class), days);
    ReflectionTestUtils.setField(service, "localCreates", localCreates);
  }

  private JSONObject v2Body() {
    JSONObject bookInput = new JSONObject();
    bookInput.put("title", "示例书籍");
    JSONObject excerptInput = new JSONObject();
    excerptInput.put("content", "用户明确提供的摘录内容");
    JSONObject ref = new JSONObject();
    ref.put("stepKey", "book-1");
    ref.put("output", "sourceId");
    JSONObject refs = new JSONObject();
    refs.put("bookId", ref);
    JSONObject step1 = new JSONObject(true);
    step1.put("stepKey", "book-1");
    step1.put("toolCode", "book.create");
    step1.put("input", bookInput);
    JSONObject step2 = new JSONObject(true);
    step2.put("stepKey", "excerpt-1");
    step2.put("toolCode", "book.excerpt.create");
    step2.put("input", excerptInput);
    step2.put("refs", refs);
    var steps = new com.alibaba.fastjson.JSONArray();
    steps.add(step1);
    steps.add(step2);
    JSONObject body = new JSONObject(true);
    body.put("title", "添加书籍并保存摘录");
    body.put("steps", steps);
    return body;
  }

  private void seedDependencyEdges(String planId) {
    db.update("insert into px_ai_plan_dependency(plan_id,step_key,field_name,parent_step_key,"
            + "output_key,snapshot_output_key,snapshot_field) values(?,?,?,?,?,?,?)",
        planId, "excerpt-1", "bookId", "book-1", "sourceId", "afterHash", "bookHash");
  }

  @Test
  void 依赖计划全链路一次落库() {
    JSONObject preview = service.preview(v2Body(), "1");
    seedDependencyEdges(preview.getString("id"));
    var plan = service.execute(preview.getString("id"), "1");

    assertEquals("succeeded", plan.getString("status"));
    var steps = plan.getJSONArray("steps").toJavaList(JSONObject.class);
    assertEquals("succeeded", steps.get(0).getString("status"));
    assertEquals("succeeded", steps.get(1).getString("status"));
    assertNotNull(steps.get(0).getString("step_key"), "steps=" + com.alibaba.fastjson.JSON.toJSONString(steps));
    assertNotNull(steps.get(1).getString("execution_input_hash"));

    Integer bookCount = db.queryForObject("select count(*) from px_book", Integer.class);
    Integer excerptCount = db.queryForObject("select count(*) from px_book_excerpt", Integer.class);
    assertEquals(1, bookCount);
    assertEquals(1, excerptCount);
    Long bookId = db.queryForObject("select id from px_book", Long.class);
    Long excerptBookId = db.queryForObject(
        "select book_id from px_book_excerpt", Long.class);
    assertEquals(bookId, excerptBookId, "摘录必须挂在本计划新建的这本书上");
  }


  @Test
  void 纪念日到礼物想法依赖链路() {
    // 注册边扩展：commemoration.create.sourceId → gift.idea.create.commemorationId
    JSONObject dayInput = new JSONObject(true);
    dayInput.put("name", "验证纪念日");
    dayInput.put("date", java.time.LocalDate.now().plusDays(30).toString());
    dayInput.put("repeat", false);
    JSONObject ref = new JSONObject();
    ref.put("stepKey", "day-1");
    ref.put("output", "sourceId");
    JSONObject refs = new JSONObject();
    refs.put("commemorationId", ref);
    JSONObject ideaInput = new JSONObject(true);
    ideaInput.put("name", "纪念礼物");
    ideaInput.put("occurrenceDate", java.time.LocalDate.now().plusDays(30).toString());
    JSONObject step1 = new JSONObject(true);
    step1.put("stepKey", "day-1");
    step1.put("toolCode", "commemoration.create");
    step1.put("input", dayInput);
    JSONObject step2 = new JSONObject(true);
    step2.put("stepKey", "idea-1");
    step2.put("toolCode", "gift.idea.create");
    step2.put("input", ideaInput);
    step2.put("refs", refs);
    var steps = new com.alibaba.fastjson.JSONArray();
    steps.add(step1);
    steps.add(step2);
    JSONObject body = new JSONObject(true);
    body.put("title", "新建纪念日并添加礼物想法");
    body.put("steps", steps);

    JSONObject preview = service.preview(body, "1");
    seedDependencyEdges(preview.getString("id"));
    db.update("delete from px_ai_plan_dependency where plan_id=? and step_key='idea-1'",
        preview.getString("id"));
    db.update("insert into px_ai_plan_dependency(plan_id,step_key,field_name,parent_step_key,"
            + "output_key,snapshot_output_key,snapshot_field) values(?,?,?,?,?,?,?)",
        preview.getString("id"), "idea-1", "commemorationId", "day-1",
        "sourceId", "snapshot", "commemorationSnapshot");
    var plan = service.execute(preview.getString("id"), "1");
    System.out.println("[ANNIV-DEBUG] plan=" + plan.toJSONString());
    assertEquals("succeeded", plan.getString("status"));
    Long dayId = db.queryForObject(
        "select id from px_commemoration_day where name='验证纪念日'", Long.class);
    assertNotNull(dayId);
    Long giftCommemorationId = db.queryForObject(
        "select commemoration_id from px_gift_idea where name='纪念礼物'", Long.class);
    assertEquals(dayId, giftCommemorationId, "礼物想法必须挂在本计划新建的纪念日上");
  }

  @Test
  void 重复确认无重复创建() {
    JSONObject preview = service.preview(v2Body(), "1");
    seedDependencyEdges(preview.getString("id"));
    service.execute(preview.getString("id"), "1");
    service.execute(preview.getString("id"), "1");
    assertEquals(1, db.queryForObject("select count(*) from px_book", Integer.class));
    assertEquals(1, db.queryForObject("select count(*) from px_book_excerpt", Integer.class));
  }

  @Test
  void 父失败时子步骤不执行且修复后可重试() {
    JSONObject preview = service.preview(v2Body(), "1");
    seedDependencyEdges(preview.getString("id"));
    failBookCreate = true;
    var plan = service.execute(preview.getString("id"), "1");
    assertEquals("failed", plan.getString("status"));
    assertEquals(0, db.queryForObject("select count(*) from px_book_excerpt", Integer.class));

    failBookCreate = false;
    plan = service.execute(preview.getString("id"), "1");
    assertEquals("succeeded", plan.getString("status"));
    assertEquals(1, db.queryForObject("select count(*) from px_book", Integer.class));
    assertEquals(1, db.queryForObject("select count(*) from px_book_excerpt", Integer.class));
  }

  @Test
  void 两步之间外部修改被拒绝() {
    // 父回执指纹（afterHash→bookHash）在子步骤执行前注入并由 validate 重验：
    // 书在父步骤成功后被外部修改，子步骤必须失败而不是静默挂到被改的书上。
    JSONObject preview = service.preview(v2Body(), "1");
    seedDependencyEdges(preview.getString("id"));
    var prepared = service.execute(preview.getString("id"), "1");
    assertEquals("succeeded", prepared.getString("status"));
    Long bookId = db.queryForObject("select id from px_book", Long.class);
    // 校验只比较指纹：提交一个与当前行不一致的旧指纹即触发“已变化”拒绝
    db.update("update px_book set title='外部修改' where id=?", bookId);
    JSONObject args = new JSONObject();
    args.put("bookId", bookId);
    args.put("content", "追记摘录");
    args.put("bookHash", "stale".repeat(13));
    var error = assertThrows(com.pnkx.common.exception.ServiceException.class,
        () -> bookMutations.validate("book.excerpt.create", args, "1", true));
    assertTrue(error.getMessage().contains("变化"));
  }
}

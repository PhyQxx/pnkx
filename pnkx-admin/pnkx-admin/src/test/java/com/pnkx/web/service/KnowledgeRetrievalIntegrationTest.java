package com.pnkx.web.service;

import static org.junit.jupiter.api.Assertions.*;

import com.pnkx.chat.knowledge.KnowledgeCitationService;
import com.pnkx.chat.knowledge.KnowledgeIndexService;
import com.pnkx.chat.knowledge.KnowledgeRetrievalService;
import com.pnkx.chat.knowledge.KnowledgeSourceAdapters;
import com.pnkx.chat.knowledge.KnowledgeVectorService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * C06/C07 核心：索引可见性隔离（跨用户/公开私有转换/删除即失效）、中文召回与引用签名。
 * 两个隔离用户 + 公开与私人文档。
 */
@EnabledIfEnvironmentVariable(
    named = "PNKX_TEST_MYSQL_URL",
    matches = "jdbc:mysql://127\\.0\\.0\\.1:.*?/pnkx_test.*")
class KnowledgeRetrievalIntegrationTest {

  JdbcTemplate db;
  KnowledgeSourceAdapters adapters;
  KnowledgeIndexService index;
  KnowledgeRetrievalService retrieval;

  @BeforeEach
  void setup() throws Exception {
    // 独立 schema：与依赖计划等集成测试的表结构互不污染（各自 drop/create 同名表会交叉残留）
    String url = System.getenv("PNKX_TEST_MYSQL_URL").replace("/pnkx_test", "/pnkx_test_knowledge");
    var admin = new JdbcTemplate(new DriverManagerDataSource(
        System.getenv("PNKX_TEST_MYSQL_URL").replaceFirst("/pnkx_test.*$", "/mysql"),
        "root", "pnkx_local_test_only"));
    admin.execute("drop database if exists pnkx_test_knowledge");
    admin.execute("create database pnkx_test_knowledge default charset utf8mb4 collate utf8mb4_bin");
    var ds = new DriverManagerDataSource(url, "root", "pnkx_local_test_only");
    db = new JdbcTemplate(ds);
    for (String table :
        List.of(
            "px_ai_knowledge_chunk",
            "px_ai_knowledge_document",
            "px_ai_knowledge_outbox",
            "px_note",
            "px_book_excerpt",
            "px_book",
            "px_article"))
      db.execute("drop table if exists " + table);
    for (String file :
        List.of(
            "V1.9.24__ai_knowledge.sql")) {
      for (String sql : Files.readString(Path.of("src/main/resources/db/migration/" + file)).split(";"))
        if (!sql.isBlank()) db.execute(sql);
    }
    db.execute("""
        create table px_note(
          id bigint auto_increment primary key,
          title varchar(200),
          content longtext,
          del_flag char(1) default '0',
          create_by varchar(64),
          update_time datetime null
        ) engine=InnoDB""");
    db.execute("""
        create table px_article(
          id bigint auto_increment primary key,
          title varchar(200),
          content longtext,
          rich_text longtext null,
          open char(1) default '0',
          state char(1) default '0',
          version varchar(64) null
        ) engine=InnoDB""");
    db.execute("""
        create table px_book(
          id bigint auto_increment primary key,
          title varchar(200),
          del_flag char(1) default '0',
          create_by varchar(64)
        ) engine=InnoDB""");
    db.execute("""
        create table px_book_excerpt(
          id bigint auto_increment primary key,
          book_id bigint,
          content longtext,
          del_flag char(1) default '0',
          create_by varchar(64),
          update_time datetime null
        ) engine=InnoDB""");

    adapters = new KnowledgeSourceAdapters(db);
    index = new KnowledgeIndexService(db, adapters);
    var citations = new KnowledgeCitationService(db, "test-salt");
    retrieval = new KnowledgeRetrievalService(db, citations, adapters,
            new KnowledgeVectorService(db, new com.pnkx.ai.embedding.EmbeddingProvider() {
                @Override public String model() { return "test-embed"; }
                @Override public int dims() { return 0; }  // dims=0：提供方不可用，向量检索禁用
                @Override public java.util.List<float[]> embed(java.util.List<String> texts) { return java.util.List.of(); }
            }));
  }

  private void seed() {
    try {
      var conn = db.getDataSource().getConnection();
      System.out.println("[DIAG] driver=" + new com.mysql.cj.jdbc.Driver().getMajorVersion() + "."
          + new com.mysql.cj.jdbc.Driver().getMinorVersion() + " url=" + conn.getMetaData().getURL());
      var st = conn.createStatement();
      try {
        st.execute("insert into px_book(title,create_by) values('diag-insert')");
        System.out.println("[DIAG] direct insert OK");
      } catch (java.sql.SQLException directError) {
        System.out.println("[DIAG] direct insert FAIL code=" + directError.getErrorCode()
            + " msg=" + directError.getMessage());
      }
      conn.close();
    } catch (Exception metaError) {
      System.out.println("[DIAG] meta fail " + metaError);
    }
    db.update("insert into px_article(title,content,open,state) values(?,?,?,?)",
        "public-article-pnkx-design", "pnkx design ideas and goals", "1", "1");
    db.update("insert into px_note(title,content,del_flag,create_by,update_time) values(?,?,?,?,now())",
        "my-note", "liu-cixin-sci-fi", "0", "7");
    db.update("insert into px_book(title,create_by) values(?,?)", "ascii-book", "7");
    db.update("insert into px_book_excerpt(book_id,content,del_flag,create_by,update_time) "
            + "values((select id from px_book limit 1),?, '0','7',now())", "dark-forest-rule");
  }

  @Test
  void 中文召回与引用签名可展开() {
    seed();
    index.index("blog", 1L, null, "index");
    index.index("note", 1L, 7L, "index");
    index.index("book_excerpt", 1L, 7L, "index");

    // owner 7 可见全部（公开 + 本人私人）
    var hits = retrieval.search(7L, "pnkx design", null);
    assertFalse(hits.isEmpty(), "公开文章应被召回");
    var hit = hits.get(0);
    assertEquals("blog", hit.sourceType());
    var expanded = retrieval.expand(7L, hit.citationId());
    assertNotNull(expanded);
    assertTrue(expanded.contains("pnkx"));
  }

  @Test
  void 跨用户隔离与删除即失效() {
    seed();
    index.index("note", 1L, 7L, "index");
    // 用户 8 检索不到用户 7 的私人笔记
    assertTrue(retrieval.search(8L, "liu-cixin sci-fi", null).isEmpty(), "私人笔记不得跨用户召回");
    // 用户 7 可见
    assertEquals(1, retrieval.search(7L, "liu-cixin sci-fi", null).size());

    // 公开转私有（模拟：open 改 0）后公开检索失效
    index.index("blog", 1L, null, "index");
    db.update("update px_article set open='0' where id=1");
    assertTrue(retrieval.search(7L, "pnkx design", null).isEmpty(), "转私有后不得再召回");
    index.index("blog", 1L, null, "index");
    assertTrue(retrieval.search(7L, "pnkx design", null).isEmpty(), "重索引时适配器已判不可索引");

    // 删除后失效
    db.update("update px_note set del_flag='1' where id=1");
    assertTrue(retrieval.search(7L, "liu-cixin sci-fi", null).isEmpty(), "删除后不得再召回");
    index.index("note", 1L, 7L, "index");
    assertTrue(retrieval.search(7L, "liu-cixin sci-fi", null).isEmpty());
  }

  @Test
  void 引用签名不可伪造() {
    seed();
    index.index("note", 1L, 7L, "index");
    var hits = retrieval.search(7L, "liu-cixin", null);
    assertEquals(1, hits.size());
    String citationId = hits.get(0).citationId();
    // 用户 8 用他人 citationId 无法展开
    assertNull(retrieval.expand(8L, citationId));
    // 随机 ID
    assertNull(retrieval.expand(7L, "0123456789abcdef"));
  }

  @Test
  void 摘录随父书删除失效() {
    seed();
    index.index("book_excerpt", 1L, 7L, "index");
    db.update("update px_book set del_flag='1' where id=(select book_id from px_book_excerpt limit 1)");
    assertTrue(retrieval.search(7L, "dark-forest", null).isEmpty(), "父书删除后摘录不得召回");
    index.index("book_excerpt", 1L, 7L, "index");
    assertTrue(retrieval.search(7L, "dark-forest", null).isEmpty());
  }
}

package com.pnkx.chat.knowledge;

import com.pnkx.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识来源适配实现。首期五来源：公开已发布博客文章、本人未删笔记、本人有效摘录（父书校验）、
 * 启用的自定义回复（scope=public）、本人未删网页收藏（scope=user）。
 * 日记、药箱、财务、共享空间不在注册表内，永不进入知识索引。
 * 全部在此刻直查并重新鉴权：来源已删除、转私有或未发布即不可索引。
 */
@Component
public class KnowledgeSourceAdapters {

    public static final Set<String> SUPPORTED =
            Set.of("blog", "note", "book_excerpt", "custom_reply", "web_article");

    private final JdbcTemplate db;

    public KnowledgeSourceAdapters(JdbcTemplate db) {
        this.db = db;
    }

    public boolean supports(String sourceType) {
        return SUPPORTED.contains(sourceType);
    }

    public boolean indexable(String sourceType, long sourceId, Long ownerId) {
        return export(sourceType, sourceId, ownerId) != null;
    }

    /** 当前可索引时导出规范文档；来源不可见或已删除返回 null。 */
    public KnowledgeDocument export(String sourceType, long sourceId, Long ownerId) {
        return switch (sourceType) {
            case "blog" -> exportArticle(sourceId);
            case "note" -> exportNote(sourceId, ownerId);
            case "book_excerpt" -> exportExcerpt(sourceId, ownerId);
            case "custom_reply" -> exportCustomReply(sourceId);
            case "web_article" -> exportWebArticle(sourceId, ownerId);
            default -> null;
        };
    }

    public String title(String sourceType, long sourceId, Long ownerId) {
        KnowledgeDocument doc = export(sourceType, sourceId, ownerId);
        return doc == null ? null : doc.title();
    }

    /** 公开且已发布的博客文章；scope=public。 */
    private KnowledgeDocument exportArticle(long sourceId) {
        var rows = db.queryForList(
                "select id,title,content,rich_text,open,state from px_article where id=?", sourceId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        if (!"1".equals(String.valueOf(row.get("open"))) || !"1".equals(String.valueOf(row.get("state")))) {
            return null;
        }
        String content = text(row.get("content"));
        if (content.isBlank()) content = text(row.get("rich_text"));
        String version = sha256("blog|" + content);
        return new KnowledgeDocument(sourceId, null, "public",
                text(row.get("title")), stripHtml(content), version);
    }

    /** 本人未删笔记；scope=user。 */
    private KnowledgeDocument exportNote(long sourceId, Long ownerId) {
        var rows = db.queryForList(
                "select id,title,content,del_flag,create_by,update_time from px_note where id=?", sourceId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        if (deleted(row.get("del_flag"))) return null;
        if (!owned(row.get("create_by"), ownerId)) return null;
        String content = text(row.get("content"));
        String version = sha256("note|" + content + "|" + row.get("update_time"));
        return new KnowledgeDocument(sourceId, ownerId, "user",
                text(row.get("title")), stripHtml(content), version);
    }

    /** 本人有效书籍摘录：摘录未删且父书未删；scope=user。 */
    private KnowledgeDocument exportExcerpt(long sourceId, Long ownerId) {
        var rows = db.queryForList(
                "select e.id,e.content,e.del_flag,e.create_by,e.update_time,b.del_flag book_deleted "
                        + "from px_book_excerpt e left join px_book b on b.id=e.book_id where e.id=?",
                sourceId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        if (deleted(row.get("del_flag")) || deleted(row.get("book_deleted"))) return null;
        if (!owned(row.get("create_by"), ownerId)) return null;
        String content = text(row.get("content"));
        String version = sha256("book_excerpt|" + content + "|" + row.get("update_time"));
        String bookTitle = bookTitleOf(sourceId);
        return new KnowledgeDocument(sourceId, ownerId, "user",
                bookTitle == null ? "读书摘录" : "读书摘录 · " + bookTitle,
                stripHtml(content), version);
    }

    /** 启用的自定义回复；scope=public（规则面向所有渠道访客）。 */
    private KnowledgeDocument exportCustomReply(long sourceId) {
        var rows = db.queryForList(
                "select id,rule_name,enabled from px_custom_reply_rule where id=?", sourceId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        if (!Boolean.TRUE.equals(row.get("enabled"))
                && !"1".equals(String.valueOf(row.get("enabled")))) {
            return null;
        }
        var contents = db.queryForList(
                "select content from px_custom_reply_content where rule_id=? order by id", sourceId);
        StringBuilder content = new StringBuilder();
        for (var c : contents) {
            if (c.get("content") != null) content.append(c.get("content")).append('\n');
        }
        if (content.isEmpty()) return null;
        String version = sha256("custom_reply|" + content);
        return new KnowledgeDocument(sourceId, null, "public",
                "自定义回复 · " + text(row.get("rule_name")), content.toString(), version);
    }

    /** 本人未删网页收藏（含正文纯文本）；scope=user。 */
    private KnowledgeDocument exportWebArticle(long sourceId, Long ownerId) {
        var rows = db.queryForList(
                "select id,title,url,content_text,summary,del_flag,create_by,update_time "
                        + "from px_web_article where id=?", sourceId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        if (deleted(row.get("del_flag"))) return null;
        if (!owned(row.get("create_by"), ownerId)) return null;
        String content = text(row.get("content_text"));
        if (content.isBlank()) content = text(row.get("summary"));
        if (content.isBlank()) return null;
        String version = sha256("web_article|" + content + "|" + row.get("update_time"));
        return new KnowledgeDocument(sourceId, ownerId, "user",
                "网页收藏 · " + text(row.get("title")), stripHtml(content), version);
    }

    private String bookTitleOf(long excerptId) {
        List<Map<String, Object>> rows = db.queryForList(
                "select b.title from px_book_excerpt e join px_book b on b.id=e.book_id where e.id=?",
                excerptId);
        return rows.isEmpty() || rows.get(0).get("title") == null
                ? null : String.valueOf(rows.get(0).get("title"));
    }

    private static boolean deleted(Object delFlag) {
        return "1".equals(String.valueOf(delFlag)) || Boolean.TRUE.equals(delFlag);
    }

    private static boolean owned(Object createBy, Long ownerId) {
        return createBy != null && ownerId != null
                && String.valueOf(ownerId).equals(String.valueOf(createBy));
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String stripHtml(String content) {
        return content == null ? "" : content.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new ServiceException(e.getMessage());
        }
    }
}

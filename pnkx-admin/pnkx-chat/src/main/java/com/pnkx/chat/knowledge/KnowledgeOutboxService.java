package com.pnkx.chat.knowledge;

import com.pnkx.common.event.KnowledgeSourceChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

/**
 * 索引 outbox：领域事务内写入（BEFORE_COMMIT 同事务），监听器随后同步尝试索引；
 * 索引失败不回滚领域事务，outbox 行保留 pending 由 {@link #retryPending()} 重试。
 * 同 (sourceType,sourceId,targetVersion,action) 去重；旧版本不能覆盖新版本。
 */
@Service
public class KnowledgeOutboxService {
    private static final Logger logger = LoggerFactory.getLogger(KnowledgeOutboxService.class);

    private final JdbcTemplate db;
    private final KnowledgeIndexService indexService;
    private final KnowledgeSourceAdapters adapters;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeIndexGate gate;

    public KnowledgeOutboxService(JdbcTemplate db, KnowledgeIndexService indexService,
                                  KnowledgeSourceAdapters adapters) {
        this.db = db;
        this.indexService = indexService;
        this.adapters = adapters;
    }

    /** 领域事务提交前调用：同事务写 outbox，随后同步索引一次（失败仅记 pending）。 */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onSourceChanged(KnowledgeSourceChangedEvent event) {
        // 开关关闭时不索引、不写 outbox；开启后新写入自动索引（存量重建走 worker）
        if (gate != null && !gate.indexingEnabled()) return;
        if (!adapters.supports(event.sourceType())) return;
        KnowledgeDocument doc = "index".equals(event.action())
                ? adapters.export(event.sourceType(), event.sourceId(), event.ownerId())
                : null;
        String version = doc == null ? "deleted:" + System.currentTimeMillis() : doc.sourceVersion();
        String action = doc == null ? "delete" : "index";
        int inserted = db.update(
                "INSERT IGNORE INTO px_ai_knowledge_outbox(source_type,source_id,target_version,action) "
                        + "VALUES(?,?,?,?)",
                event.sourceType(), String.valueOf(event.sourceId()), version, action);
        if (inserted == 0) return; // 同版本已登记
        try {
            boolean applied = indexService.index(event.sourceType(), event.sourceId(),
                    event.ownerId(), action);
            db.update("update px_ai_knowledge_outbox set status='done',update_time=now(3) "
                            + "where source_type=? and source_id=? and target_version=? and action=? and status='pending'",
                    event.sourceType(), String.valueOf(event.sourceId()), version, action);
            if (!applied && !"delete".equals(action)) {
                logger.info("知识来源当前不可索引，已登记待重试 type={} id={}", event.sourceType(), event.sourceId());
            }
        } catch (Exception failure) {
            markPending(event.sourceType(), String.valueOf(event.sourceId()), version, action, failure);
        }
    }


    /** 存量重建（管理员手动触发）：扫描来源表写入 outbox，由本方法同步索引；失败保留 pending。 */
    public int rebuild(String sourceType) {
        if (!adapters.supports(sourceType)) return 0;
        String table = switch (sourceType) {
            case "blog" -> "px_article";
            case "note" -> "px_note";
            case "book_excerpt" -> "px_book_excerpt";
            case "custom_reply" -> "px_custom_reply_rule";
            case "web_article" -> "px_web_article";
            default -> null;
        };
        if (table == null) return 0;
        var rows = db.queryForList("select id, create_by createBy from " + table);
        int indexed = 0;
        for (var row : rows) {
            long id = ((Number) row.get("id")).longValue();
            Long owner = row.get("createBy") == null ? null
                    : Long.valueOf(String.valueOf(row.get("createBy")));
            try {
                if (indexService.index(sourceType, id, owner, "index")) indexed++;
            } catch (Exception failure) {
                logger.warn("存量重建失败 type={} id={} : {}", sourceType, id, failure.getMessage());
            }
        }
        return indexed;
    }

    /** worker：限时重试 pending 行（乱序旧版本直接丢弃）。由 sys_job 手动配置调用。 */
    public int retryPending() {
        var rows = db.queryForList(
                "select id,source_type sourceType,source_id sourceId,target_version targetVersion,"
                        + "action from px_ai_knowledge_outbox where status='pending' "
                        + "and (next_retry_at is null or next_retry_at < now(3)) limit 50");
        int applied = 0;
        for (var row : rows) {
            String type = (String) row.get("sourceType");
            long sourceId = Long.parseLong(String.valueOf(row.get("sourceId")));
            String version = (String) row.get("targetVersion");
            String action = (String) row.get("action");
            try {
                if (indexService.index(type, sourceId, currentOwner(type, sourceId), action)) applied++;
                db.update("update px_ai_knowledge_outbox set status='done',update_time=now(3) where id=?",
                        row.get("id"));
            } catch (Exception failure) {
                markPending(type, String.valueOf(sourceId), version, action, failure);
            }
        }
        return applied;
    }

    /** 当前归属重查：来源已转移或删除时按不可索引处理（worker 路径无 ownerId 上下文）。 */
    private Long currentOwner(String type, long sourceId) {
        var rows = db.queryForList(
                "select owner_id ownerId from px_ai_knowledge_document where scope='user' and"
                    + " source_type=? and source_id=?",
                type, String.valueOf(sourceId));
        return rows.isEmpty() ? null : ((Number) rows.get(0).get("ownerId")).longValue();
    }

    private void markPending(String type, String sourceId, String version, String action, Exception failure) {
        logger.warn("知识索引待重试 type={} id={} : {}", type, sourceId, failure.getMessage());
        db.update("update px_ai_knowledge_outbox set status='pending',attempts=attempts+1,"
                        + "last_error=?,next_retry_at=? "
                        + "where source_type=? and source_id=? and target_version=? and action=?",
                truncate(failure.getMessage()), LocalDateTime.now().plusMinutes(5),
                type, sourceId, version, action);
    }

    private static String truncate(String message) {
        if (message == null) return null;
        return message.length() > 255 ? message.substring(0, 255) : message;
    }
}

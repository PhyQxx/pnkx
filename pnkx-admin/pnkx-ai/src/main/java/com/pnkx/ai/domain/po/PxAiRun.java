package com.pnkx.ai.domain.po;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通用 AI 运行记录 px_ai_run。仅承担追踪/调度职责，不是第二套会话锁或内容权威；
 * 与会话通过 runId/turnId 关联。
 */
@Data
public class PxAiRun {
    private Long id;
    /** 去重主体：登录用户由 owner 派生，公开渠道由验证后的渠道主体派生 */
    private String actorKey;
    /** 权限隔离所需 owner；公开渠道主体为 null */
    private Long ownerId;
    private String channel;
    /** sha256(requestId) 固定长度，避免索引长度问题 */
    private String requestKey;
    /** 请求内容摘要；同 requestKey 不同 input_hash 返回冲突 */
    private String inputHash;
    private String profile;
    private String sessionId;
    private String turnId;
    /** queued/running/succeeded/failed/cancelled */
    private String status;
    private String leaseOwner;
    private LocalDateTime leaseUntil;
    private LocalDateTime heartbeat;
    private String configVersion;
    private String promptVersion;
    private String schemaVersion;
    private Long modelId;
    /** UTC 墙上截止时间；deadlineNanos 只在当前进程内使用，不序列化复用 */
    private LocalDateTime deadlineAt;
    private String payloadRef;
    private String resultRef;
    private String errorCode;
    private Long inputTokens;
    private Long outputTokens;
    /** model_reported/estimated/unknown */
    private String usageSource;
    private LocalDateTime createTime;
    private LocalDateTime endTime;
}

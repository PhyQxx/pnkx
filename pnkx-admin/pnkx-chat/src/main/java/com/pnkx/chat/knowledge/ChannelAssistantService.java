package com.pnkx.chat.knowledge;

import com.pnkx.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.List;
import java.util.Map;

/**
 * 渠道路由（文档 §9.1）：群聊/未绑定用户只使用公开知识 Profile（公开文章检索），
 * 不自动开放私人查询；已绑定私聊用户首期也只开放本人只读知识检索；写需求返回
 * 管理端入口。渠道消息“确认”不作为数据库计划确认凭证。
 */
@Service
public class ChannelAssistantService {

    private final ChannelBindingService bindings;
    private final KnowledgeRetrievalService retrieval;
    private final JdbcTemplate db;

    public ChannelAssistantService(ChannelBindingService bindings,
                                   KnowledgeRetrievalService retrieval, JdbcTemplate db) {
        this.bindings = bindings;
        this.retrieval = retrieval;
        this.db = db;
    }

    public record ChannelAnswer(String reply, List<Map<String, Object>> sources) {}

    /**
     * 渠道问答：无论群聊/私聊/是否绑定，首期都只检索公开知识来源（scope=public）；
     * 未命中返回安全简短答案与站内入口，不暴露私人数据。
     * 私人检索（本人笔记/摘录）仅在绑定用户的私聊中开放，roomKey 为 null 表示私聊。
     */
    public ChannelAnswer answer(String provider, String botId, String roomKey, String senderSubject,
                                String question) {
        if (question == null || question.isBlank() || question.length() > 2000) {
            return new ChannelAnswer("请发送 1 至 2000 字的问题。", List.of());
        }
        Optional<Long> owner = bindings.resolveSystemUser(provider, senderSubject);
        boolean privateChat = roomKey == null;
        // 群聊或未绑定：仅公开来源；绑定用户私聊：公开 + 本人来源
        long queryOwner = owner.orElse(0L);
        var hits = retrieval.search(queryOwner, question,
                owner.isPresent() && privateChat ? null : java.util.Set.of("blog"));
        if (hits.isEmpty()) {
            return new ChannelAnswer("暂时没有找到相关资料；更多内容请登录站点查看。", List.of());
        }
        StringBuilder reply = new StringBuilder();
        var sources = new java.util.ArrayList<Map<String, Object>>();
        for (int i = 0; i < hits.size(); i++) {
            var hit = hits.get(i);
            reply.append("[").append(i + 1).append("] ").append(hit.title()).append("\n")
                    .append(hit.snippet()).append("\n\n");
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("index", i + 1);
            source.put("sourceType", hit.sourceType());
            source.put("sourceId", hit.sourceId());
            source.put("title", hit.title());
            sources.add(source);
        }
        reply.append("来源详情请登录站点查看。");
        return new ChannelAnswer(reply.toString(), sources);
    }

    /** 已绑定用户在管理端发起绑定码。 */
    public String startBinding(long ownerUserId, String provider, String externalSubject) {
        if (ownerUserId <= 0) throw new ServiceException("需要有效登录身份");
        return bindings.startBinding(ownerUserId, provider, externalSubject);
    }

    public boolean confirmBinding(String provider, String externalSubject, String code) {
        return bindings.confirmBinding(provider, externalSubject, code);
    }

    public void unbind(long ownerUserId, String provider, String externalSubject) {
        bindings.unbind(ownerUserId, provider, externalSubject);
    }
}

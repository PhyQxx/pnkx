package com.pnkx.web.service.agent.profile;

import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentBudget;
import com.pnkx.ai.runtime.AgentProfile;
import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.tool.AgentTool;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * 普通对话 Profile：不注册任何工具，单轮直接回复。模型回复以 text-delta 事件增量透出，
 * 并沿用与旧 chatStream 一致的多模型回退链；提示词与模型由入口按请求传入
 * （后台固定提示词、博客游客提示词），未传入时使用本类的兜底提示词。
 * 对话经此登记 px_ai_run 并记录 token 用量，模型拿不到任何工具或身份。
 */
@Component
public class ChatProfile implements AgentProfile {

    public static final String KEY = "chat";

    @Override public String key() { return KEY; }

    @Override public Set<String> capabilities() { return Set.of(KEY); }

    @Override public String systemPrompt() {
        return "你是一个友好、可靠的助手。回答准确、简洁；不确定时如实说明。";
    }

    @Override
    public List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal) {
        return List.of();
    }

    // 普通对话：单轮、零工具；时长由请求上下文的总时限约束。
    @Override public AgentBudget budget() {
        return new AgentBudget(1, 0, 0, Duration.ofSeconds(180));
    }

    @Override public boolean streamTextDelta() { return true; }

    @Override public boolean modelFallback() { return true; }
}

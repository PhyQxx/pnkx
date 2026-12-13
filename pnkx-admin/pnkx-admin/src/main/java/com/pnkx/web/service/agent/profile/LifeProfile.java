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
 * 生活助手 Profile：声明 {@code life} 能力、默认预算与降级策略。
 * 实际工具集与会话状态仍由 {@code LifeAssistantAgent} 按请求动态装配并经 {@code executePrepared} 提交运行层。
 */
@Component
public class LifeProfile implements AgentProfile {

    public static final String KEY = "life";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public Set<String> capabilities() {
        return Set.of(KEY);
    }

    @Override
    public String systemPrompt() {
        return "你是个人生活助手，负责查询个人生活数据并按需准备需要用户确认的操作草稿。";
    }

    @Override
    public List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal) {
        return List.of();
    }

    @Override
    public AgentBudget budget() {
        return new AgentBudget(4, 8, 8, Duration.ofSeconds(180));
    }

    @Override
    public boolean modelFallback() {
        return true;
    }
}

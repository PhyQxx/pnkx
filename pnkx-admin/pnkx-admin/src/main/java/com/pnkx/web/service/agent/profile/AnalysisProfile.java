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
 * 专题分析 Profile：用于账单分析、日记分析等只读数据叙事场景，不注册任何工具，
 * 由应用层预先查询精确统计或受限样本后作为上下文输入。
 * 经由 AgentScopeRuntime 统一登记 px_ai_run 并记录 Token 用量与多模型降级。
 */
@Component
public class AnalysisProfile implements AgentProfile {

    public static final String KEY = "analysis";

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
        return "你是生活数据分析助手，基于给定的统计证据表或样本进行客观、简洁的分析。";
    }

    @Override
    public List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal) {
        return List.of();
    }

    @Override
    public AgentBudget budget() {
        return new AgentBudget(1, 0, 0, Duration.ofSeconds(120));
    }

    @Override
    public boolean streamTextDelta() {
        return true;
    }

    @Override
    public boolean modelFallback() {
        return true;
    }
}

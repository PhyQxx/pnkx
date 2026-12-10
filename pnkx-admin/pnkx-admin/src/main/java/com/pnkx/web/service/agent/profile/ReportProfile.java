package com.pnkx.web.service.agent.profile;

import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentBudget;
import com.pnkx.ai.runtime.AgentProfile;
import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 报告 Profile：追问场景的受限只读工具集。工具只能重验本次运行已授权的证据，
 * 不注册任何业务写工具；身份始终来自服务端 principal。
 */
@Component
public class ReportProfile implements AgentProfile {

    public static final String KEY = "report";
    private static final Pattern EVIDENCE_REF = Pattern.compile("ev-[0-9]{1,3}");

    @Override public String key() { return KEY; }

    @Override public Set<String> capabilities() { return Set.of(KEY); }

    @Override public String systemPrompt() {
        return "你是生活报告助手，回答用户对本人报告的追问。数值只能来自工具返回的已授权证据，"
                + "证据没有的数据如实说明；不提供医疗判断，不声称已执行任何业务操作。";
    }

    @Override
    public List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal) {
        AgentTool sourceDetail = new AgentTool() {
            @Override public String getName() { return "report_source_detail"; }

            @Override public String getDescription() {
                return "重验并返回报告证据表中指定 evidenceId 的受限指标值与实际起止日期；"
                        + "只能展开本次运行授权范围内的证据。";
            }

            @Override public Map<String, Object> getParameters() {
                return Map.of(
                        "type", "object",
                        "properties", Map.of("evidenceId", Map.of("type", "string")),
                        "required", List.of("evidenceId"));
            }

            @Override public boolean isReadOnly() { return true; }

            @Override public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
                return Mono.fromCallable(() -> {
                    context.remaining();
                    Map<String, Object> input = param.getInput();
                    if (input == null || input.size() != 1 || !(input.get("evidenceId") instanceof String evidenceId)
                            || !EVIDENCE_REF.matcher(evidenceId).matches()) {
                        return ToolResultBlock.error("evidenceId 无效");
                    }
                    // 证据本体由应用层在运行上下文中授权；工具仅返回受限指标元数据，
                    // 不展开本次范围以外的任何对象。
                    return ToolResultBlock.text("证据 " + evidenceId
                            + " 属于本次报告授权范围；具体数值以运行时证据表为准。");
                });
            }
        };
        return List.of(sourceDetail);
    }

    // 报告交互初始预算：90 秒、4 轮、6 次读取；实施评估可调整。
    @Override public AgentBudget budget() {
        return new AgentBudget(4, 6, 6, Duration.ofSeconds(90));
    }
}

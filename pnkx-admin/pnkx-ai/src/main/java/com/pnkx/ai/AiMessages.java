package com.pnkx.ai;

import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Frontend history is untrusted data. It can never supply a SYSTEM role. */
public final class AiMessages {
    private AiMessages() {}

    public static List<Msg> history(Object raw) {
        if (!(raw instanceof List<?> rows)) return List.of();
        List<Msg> result = new ArrayList<>();
        int budget = 12000;
        for (int i = rows.size() - 1; i >= Math.max(0, rows.size() - 20) && budget > 0; i--) {
            if (!(rows.get(i) instanceof Map<?, ?> row) || !(row.get("content") instanceof String content)) continue;
            MsgRole role = "user".equals(row.get("role")) ? MsgRole.USER
                    : "assistant".equals(row.get("role")) ? MsgRole.ASSISTANT : null;
            if (role == null || content.isBlank()) continue;
            String text = content.substring(0, Math.min(content.length(), Math.min(2000, budget)));
            result.add(0, Msg.builder().role(role).textContent(text).build());
            budget -= text.length();
        }
        return List.copyOf(result);
    }

    public static List<Msg> request(String system, List<Msg> history, String question) {
        List<Msg> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) messages.add(Msg.builder().role(MsgRole.SYSTEM).textContent(system).build());
        if (history != null) messages.addAll(history);
        messages.add(Msg.builder().role(MsgRole.USER).textContent(question == null ? "" : question).build());
        return List.copyOf(messages);
    }
}

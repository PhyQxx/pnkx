package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Spring 驱动的 AI 工具注册表，统一意图发现、调用和能力展示。 */
@Component
public class AiToolRegistry {
    private final List<IntentHandler> handlers;
    private final Map<String, IntentHandler> handlerMap;

    public AiToolRegistry(List<IntentHandler> handlers) {
        this.handlers = List.copyOf(handlers);
        this.handlerMap = Collections.unmodifiableMap(handlers.stream().collect(Collectors.toMap(
                IntentHandler::intentName, Function.identity(), (left, right) -> left, LinkedHashMap::new)));
    }

    public List<IntentHandler> handlers() { return handlers.stream().filter(IntentHandler::available).toList(); }

    public IntentHandler get(String name) {var handler=handlerMap.get(name);return handler!=null&&handler.available()?handler:null;}

    public JSONArray descriptors() {
        JSONArray result = new JSONArray();
        handlers().forEach(handler -> {
            JSONObject item = new JSONObject();
            item.put("name", handler.intentName());
            item.put("description", handler.promptDescription());
            item.put("requiresConfirmation", handler instanceof ConfirmableIntentHandler || handler instanceof AgentPlanHandler);
            result.add(item);
        });
        return result;
    }
}

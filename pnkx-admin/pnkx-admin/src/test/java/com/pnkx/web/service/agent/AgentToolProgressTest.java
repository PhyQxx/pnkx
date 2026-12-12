package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSON;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.*;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class AgentToolProgressTest {
    AgentTool tool(String name, Mono<ToolResultBlock> result) {
        return new AgentTool() {
            public String getName(){return name;}
            public String getDescription(){return "test";}
            public Map<String,Object> getParameters(){return Map.of();}
            public boolean isReadOnly(){return true;}
            public Mono<ToolResultBlock> callAsync(ToolCallParam param){return result;}
        };
    }
    List<com.alibaba.fastjson2.JSONObject> events(ByteArrayOutputStream out) {
        return Arrays.stream(out.toString(StandardCharsets.UTF_8).split("\n"))
                .filter(s -> s.startsWith("data:")).map(s -> JSON.parseObject(s.substring(5))).toList();
    }
    @Test void emitsRealSubscriptionLifecycleAndNoPrivateData() {
        var out=new ByteArrayOutputStream();var progress=new AgentToolProgress(out);
        var wrapped=progress.wrap(tool("budget_query",Mono.just(ToolResultBlock.text("private result"))));
        var call=wrapped.callAsync(ToolCallParam.builder().input(Map.of("secret","private argument")).build());
        assertEquals(0,out.size());assertTrue(wrapped.isReadOnly());call.block();
        var events=events(out);assertEquals(2,events.size());
        assertEquals(events.get(0).getString("id"),events.get(1).getString("id"));
        assertEquals("loading",events.get(0).getString("status"));assertEquals("success",events.get(1).getString("status"));
        assertEquals(Set.of("id","title","status"),events.get(0).keySet());
        assertFalse(out.toString().contains("private"));
        call.block();assertNotEquals(events.get(0).getString("id"),events(out).get(2).getString("id"));
    }
    @Test void toolErrorAndThrownErrorAreFailures() {
        for(var result:List.of(Mono.just(ToolResultBlock.error("private failure")),Mono.<ToolResultBlock>error(new IllegalStateException("secret")))) {
            var out=new ByteArrayOutputStream();
            try {new AgentToolProgress(out).wrap(tool("life_search",result)).callAsync(ToolCallParam.builder().input(Map.of()).build()).block();}
            catch(IllegalStateException expected) { /* emitted error */ }
            assertEquals("error",events(out).get(1).getString("status"));
            assertFalse(out.toString().contains("private"));assertFalse(out.toString().contains("secret"));
        }
    }
    @Test void disconnectedProgressPreventsNextToolInvocation() {
        var calls=new AtomicInteger();
        var out=new OutputStream(){public void write(int b)throws IOException{throw new IOException("closed");}};
        var wrapped=new AgentToolProgress(out).wrap(tool("life_search",Mono.fromSupplier(()->{calls.incrementAndGet();return ToolResultBlock.text("x");})));
        assertThrows(UncheckedIOException.class,()->wrapped.callAsync(ToolCallParam.builder().input(Map.of()).build()).block());
        assertEquals(0,calls.get());
    }
}

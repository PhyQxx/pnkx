package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.*;
import com.pnkx.life.service.IPxAiOperationLogService;
import com.pnkx.web.controller.tool.AiController;
import com.pnkx.web.service.intent.*;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiAgentRoutingTest {
    AiController controller;
    AiClient client;
    LifeAssistantAgent agent;
    IntentHandler fallback;
    Map<String,Object> body;
    @BeforeEach void setup() throws Exception {
        controller=new AiController();client=mock(AiClient.class);agent=mock(LifeAssistantAgent.class);
        when(agent.selectModel(any(),eq(1L))).thenReturn(1L);
        fallback=mock(IntentHandler.class);when(fallback.intentName()).thenReturn("chat");
        when(fallback.available()).thenReturn(true);
        when(fallback.handle(anyString(),any(),any())).thenAnswer(call->{
            IntentHandler.writeSse(call.getArgument(2),"legacy");return true;
        });
        var detection=mock(IntentDetectionService.class);
        when(detection.detect(any(),anyList(),anyString())).thenReturn(IntentDetectionResult.builder()
                .intent("chat").confidence(BigDecimal.ONE).slots(new JSONObject()).source("ai").build());
        when(client.context()).thenReturn(AiRequestContext.create("7","s","r",false,Duration.ofSeconds(5)));
        ReflectionTestUtils.setField(controller,"aiClient",client);
        ReflectionTestUtils.setField(controller,"lifeAssistantAgent",agent);
        ReflectionTestUtils.setField(controller,"intentDetectionService",detection);
        ReflectionTestUtils.setField(controller,"aiOperationLogService",mock(IPxAiOperationLogService.class));
        ReflectionTestUtils.setField(controller,"toolRegistry",new AiToolRegistry(List.of(fallback)));
        body=new HashMap<>(Map.of("question","q","modelId",1,"sessionId","s",
                "messages",List.of(Map.of("role","system","content","bad"),Map.of("role","user","content","history"))));
    }
    @AfterEach void cleanup() {AiClient.clearRequestContext();AiClient.clearThinkingOverride();}
    void useAgent() {
        when(agent.eligible(any(),eq(1L),eq("chat"),isNull())).thenReturn(true);
    }
    @Test void disabledPathKeepsHistoryOutsideSystemAndClearsContext() throws Exception {
        MockHttpServletResponse response=new MockHttpServletResponse();controller.chatStream(body,response);
        assertTrue(response.getContentAsString().contains("legacy"));
        verify(fallback).handle(eq("q"),argThat(data->{
            assertFalse(data.getString("systemPrompt").contains("history"));
            assertEquals(1,((List<?>)data.get("historyMessages")).size());return true;
        }),any());
        assertNull(new AiClient().context().sessionId());
        verify(agent,never()).answer(any(),any(),any(),any(),any(),any(),any());
    }
    @Test void agentFailureBeforeOutputUsesLegacyPath() throws Exception {
        useAgent();when(agent.answer(any(),anyList(),anyString(),anyLong(),any(),nullable(org.springframework.security.core.Authentication.class),any(AgentToolProgress.class)))
                .thenThrow(new IllegalStateException("fixture"));
        MockHttpServletResponse response=new MockHttpServletResponse();controller.chatStream(body,response);
        assertTrue(response.getContentAsString().contains("legacy"));
        verify(fallback).handle(anyString(),any(),any());
    }
    @Test void outputFailureAfterAgentAnswerNeverReplaysLegacyHandler() throws Exception {
        useAgent();when(agent.answer(any(),anyList(),anyString(),anyLong(),any(),nullable(org.springframework.security.core.Authentication.class),any(AgentToolProgress.class)))
                .thenReturn("answer");
        HttpServletResponse response=mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenReturn(new ServletOutputStream(){
            public boolean isReady(){return true;}
            public void setWriteListener(WriteListener listener){}
            public void write(int b)throws IOException{throw new IOException("closed");}
        });
        assertThrows(IOException.class,()->controller.chatStream(body,response));
        verify(fallback,never()).handle(anyString(),any(),any());
        assertNull(new AiClient().context().sessionId());
    }
    @Test void progressOutputFailureNeverReplaysLegacyHandler() throws Exception {
        useAgent();when(agent.answer(any(),anyList(),anyString(),anyLong(),any(),nullable(org.springframework.security.core.Authentication.class),any(AgentToolProgress.class)))
                .thenThrow(new java.io.UncheckedIOException(new IOException("closed")));
        assertThrows(IOException.class,()->controller.chatStream(body,new MockHttpServletResponse()));
        verify(fallback,never()).handle(anyString(),any(),any());
    }

    @Test void persistentSessionFailureNeverFallsBackToUncoordinatedLegacyPath() throws Exception {
        useAgent();when(agent.answer(any(),anyList(),anyString(),anyLong(),any(),nullable(org.springframework.security.core.Authentication.class),any(AgentToolProgress.class)))
                .thenThrow(new AgentConversationService.Failure("当前会话正在处理另一条请求"));
        MockHttpServletResponse response=new MockHttpServletResponse();controller.chatStream(body,response);
        assertTrue(response.getContentAsString().contains("正在处理另一条请求"));
        verify(fallback,never()).handle(anyString(),any(),any());
    }

    @Test void invalidSessionAndOversizedQuestionAreRejectedBeforeAnyModelWork() {
        body.put("sessionId","bad session");
        assertThrows(Exception.class,()->controller.chatStream(body,new MockHttpServletResponse()));
        body.put("sessionId","s");body.put("question","x".repeat(12001));
        assertThrows(Exception.class,()->controller.chatStream(body,new MockHttpServletResponse()));
        verifyNoInteractions(client,agent);
    }

}

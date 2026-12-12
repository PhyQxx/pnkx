package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiPendingActionServiceTest {

    @Test
    public void confirmationCommandsAcceptCommonUserReplies() {
        assertTrue(AiPendingActionService.isConfirmCommand("确认"));
        assertTrue(AiPendingActionService.isConfirmCommand("确认保存。"));
        assertTrue(AiPendingActionService.isConfirmCommand("ok"));
        assertFalse(AiPendingActionService.isConfirmCommand("重新记一笔午饭"));
    }

    @Test
    public void cancelCommandsAcceptCommonUserReplies() {
        assertTrue(AiPendingActionService.isCancelCommand("取消"));
        assertTrue(AiPendingActionService.isCancelCommand("不保存！"));
        assertFalse(AiPendingActionService.isCancelCommand("保存"));
    }

    @Test
    public void saveAndClearCurrentPendingAction() {
        AiPendingActionService service = new AiPendingActionService();
        // This service now persists pending actions in Redis; supply a local fixture.
        com.pnkx.common.core.redis.RedisCache redis = org.mockito.Mockito.mock(com.pnkx.common.core.redis.RedisCache.class);
        java.util.Map<String, Object> values = new java.util.HashMap<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            values.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(redis).setCacheObject(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any(java.util.concurrent.TimeUnit.class));
        org.mockito.Mockito.when(redis.getCacheObject(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> values.get(invocation.getArgument(0)));
        org.mockito.Mockito.when(redis.deleteObject(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> values.remove(invocation.getArgument(0)) != null);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "redisCache", redis);
        JSONObject draft = new JSONObject().fluentPut("money", "28");

        AiPendingActionService.PendingAction action = service.save("test-request-id", "bookkeeping", draft);

        assertNotNull(action.id());
        assertEquals("test-request-id", action.requestId());
        assertTrue(action.expireAt().isAfter(action.createdAt()));
        assertEquals("bookkeeping", service.getCurrent().intent());
        assertEquals("28", service.getCurrent().draft().getString("money"));

        service.clearCurrent();
        assertNull(service.getCurrent());
    }
}

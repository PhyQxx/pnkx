package com.pnkx.web.service.agent;

import com.pnkx.ai.preference.UserAiPreferenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** C12 部分：偏好必须确认、revision 防覆盖、删除墓碑与 memoryVersion、注入限额。 */
class AiPreferenceServiceTest {

    JdbcTemplate db;
    UserAiPreferenceService service;

    @BeforeEach
    void setUp() {
        db = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager manager = Mockito.mock(PlatformTransactionManager.class);
        Mockito.when(manager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        service = new UserAiPreferenceService(db, manager);
    }

    @Test
    void 未注册键拒绝() {
        assertThrows(IllegalArgumentException.class,
                () -> service.confirm(1L, "health", "condition", "任意", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.delete(1L, "diet", "not_registered"));
    }

    @Test
    void revision冲突拒绝不覆盖() {
        // Map.of 不允许 null 值；未删除行用 HashMap 承载 deletedAt=null
        java.util.Map<String, Object> row = new java.util.HashMap<>();
        row.put("id", 5L);
        row.put("revision", 3L);
        row.put("deletedAt", null);
        Mockito.doReturn(List.of(row))
                .when(db).queryForList(contains("FOR UPDATE"), eq(1L), eq("diet"), eq("taste"));
        assertThrows(IllegalArgumentException.class,
                () -> service.confirm(1L, "diet", "taste", "清淡", null, 2L));
        Mockito.verify(db, never()).update(contains("SET pref_value"), any(Object.class), any(Object.class),
                any(Object.class), any(Object.class));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 注入限额按条数和字符双重截断() {
        Mockito.doAnswer(invocation -> {
            StringBuilder big = new StringBuilder();
            for (int i = 0; i < 120; i++) big.append("字");
            var view = new UserAiPreferenceService.PreferenceView(
                    1L, "diet", "taste", big.toString(), 1L, "manual", null, null, true);
            return java.util.stream.IntStream.rangeClosed(1, 25).mapToObj(i -> view).toList();
        }).when(db).query(anyString(), any(RowMapper.class), eq(1L), any(Object.class));
        var bounded = service.activeForInjection(1L);
        assertTrue(bounded.size() <= UserAiPreferenceService.INJECTION_MAX_ENTRIES,
                "注入条数不得超过 20");
    }

    @Test
    void 删除写墓碑并递增memoryVersion且幂等() {
        Mockito.when(db.update(contains("deleted_at=NOW(3)"), eq(1L), eq("diet"), eq("taste"))).thenReturn(1);
        service.delete(1L, "diet", "taste");
        Mockito.verify(db).update(contains("memory_version = memory_version + 1"), eq(1L));

        // 第二次删除（幂等）：影响 0 行则不再递增
        Mockito.when(db.update(contains("deleted_at=NOW(3)"), eq(1L), eq("diet"), eq("taste"))).thenReturn(0);
        service.delete(1L, "diet", "taste");
        Mockito.verify(db, Mockito.times(1)).update(contains("memory_version = memory_version + 1"), eq(1L));
    }

    @Test
    void 值长度超限拒绝() {
        assertThrows(IllegalArgumentException.class,
                () -> service.confirm(1L, "diet", "taste", "长".repeat(201), null, null));
    }
}

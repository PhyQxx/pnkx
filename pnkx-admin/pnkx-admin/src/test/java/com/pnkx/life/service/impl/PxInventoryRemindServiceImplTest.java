package com.pnkx.life.service.impl;

import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.mapper.PxInventoryItemMapper;
import com.pnkx.life.mapper.PxLifeNotificationMapper;
import com.pnkx.system.domain.SysEmail;
import com.pnkx.system.service.ISysConfigService;
import com.pnkx.system.service.ISysEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 效期按级别推进才发、低库存 7 天内不重复；命中后聚合为一条摘要投递。 */
class PxInventoryRemindServiceImplTest {
    PxInventoryItemMapper items = mock(PxInventoryItemMapper.class);
    PxLifeNotificationMapper notifications = mock(PxLifeNotificationMapper.class);
    ISysConfigService configs = mock(ISysConfigService.class);
    ISysEmailService emails = mock(ISysEmailService.class);
    PxInventoryRemindServiceImpl service = new PxInventoryRemindServiceImpl();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "pxInventoryItemMapper", items);
        ReflectionTestUtils.setField(service, "pxLifeNotificationMapper", notifications);
        ReflectionTestUtils.setField(service, "sysConfigService", configs);
        ReflectionTestUtils.setField(service, "sysEmailService", emails);
        when(configs.selectConfigByKey("sys.inventory.remind.level.days")).thenReturn("90,30,7");
    }

    private static PxInventoryItem item(long id, String expiryInDays, String threshold, String stock, Date lowStockLastTime) {
        PxInventoryItem item = new PxInventoryItem();
        item.setId(id);
        item.setName("物品" + id);
        item.setUnit("盒");
        item.setCurrentStock(new BigDecimal(stock));
        item.setLowStockThreshold(new BigDecimal(threshold));
        item.setLowStockLastTime(lowStockLastTime);
        if (expiryInDays != null) {
            item.setExpiryDate(java.sql.Date.valueOf(LocalDate.now().plusDays(Long.parseLong(expiryInDays))));
        }
        return item;
    }

    @Test
    void expiryAlertsFireOnlyWhenTheLevelBecomesMoreUrgent() throws Exception {
        PxInventoryItem milk = item(1, "20", "0", "5", null);
        milk.setRemindStage("d90");
        when(items.selectRemindList()).thenReturn(List.of(milk));
        // 模拟数据库：提醒级别推进后写回档案
        when(items.updateRemindStage(eq(1L), any())).thenAnswer(invocation -> {
            milk.setRemindStage(invocation.getArgument(1));
            return 1;
        });
        when(items.selectRemindEmails()).thenReturn(List.of("a@b.com"));
        when(items.selectRemindUserIds()).thenReturn(List.of("1"));

        Map<String, Object> first = service.scan();
        assertEquals(1, first.get("alerts"));
        assertEquals(true, first.get("delivered"));
        verify(items).updateRemindStage(1L, "d30");
        ArgumentCaptor<SysEmail> mail = ArgumentCaptor.forClass(SysEmail.class);
        verify(emails).sendMail(mail.capture());
        assertEquals("家庭库存提醒", mail.getValue().getSubject());
        assertTrue(mail.getValue().getContent().contains("【临期】物品1"));
        assertTrue(mail.getValue().getContent().contains("剩 20 天"));
        ArgumentCaptor<PxLifeNotification> notice = ArgumentCaptor.forClass(PxLifeNotification.class);
        verify(notifications).insertPxLifeNotification(notice.capture());
        assertEquals("inventory", notice.getValue().getChannel());
        assertEquals("inventory", notice.getValue().getSourceType());
        assertEquals("1", notice.getValue().getUserId());

        // 级别没变：不再提醒
        clearInvocations(items, emails, notifications);
        assertEquals(0, service.scan().get("alerts"));
        assertEquals(false, service.scan().get("delivered"));
        verifyNoInteractions(emails);

        // 过期后级别推进：再提醒一次
        milk.setExpiryDate(java.sql.Date.valueOf(LocalDate.now().minusDays(3)));
        assertEquals(1, service.scan().get("alerts"));
        verify(items).updateRemindStage(1L, "expired");
    }

    @Test
    void lowStockAlertsRespectTheSevenDayIntervalAndItemsWithoutExpiryAreSkipped() {
        Date eightDaysAgo = Timestamp.valueOf(LocalDate.now().minusDays(8).atStartOfDay());
        PxInventoryItem old = item(1, null, "2", "1.50", eightDaysAgo);
        PxInventoryItem recent = item(2, null, "2", "0", new Date());
        PxInventoryItem plenty = item(3, null, "2", "5", null);
        when(items.selectRemindList()).thenReturn(List.of(old, recent, plenty));
        when(items.selectRemindEmails()).thenReturn(List.of());
        when(items.selectRemindUserIds()).thenReturn(List.of());

        Map<String, Object> result = service.scan();

        assertEquals(3, result.get("scanned"));
        // 没有保质期的物品不做效期提醒；低库存只在间隔期满后提醒
        assertEquals(1, result.get("alerts"));
        assertEquals(false, result.get("delivered"));
        verify(items).updateLowStockLastTime(eq(1L), any());
        verify(items, never()).updateLowStockLastTime(eq(2L), any());
        verify(items, never()).updateRemindStage(anyLong(), any());
    }

    @Test
    void blankLevelConfigTurnsExpiryAlertsOff() {
        when(configs.selectConfigByKey("sys.inventory.remind.level.days")).thenReturn("");
        PxInventoryItem expiring = item(1, "-1", "0", "1", null);
        when(items.selectRemindList()).thenReturn(List.of(expiring));
        when(items.selectRemindUserIds()).thenReturn(List.of());
        assertEquals(0, service.scan().get("alerts"));
    }

    @Test
    void levelsRankFromExpiredToTheLargestWindow() {
        List<Integer> levels = PxInventoryRemindServiceImpl.parseLevels("90, 30,7, x");
        assertEquals(List.of(7, 30, 90), levels);
        assertEquals(List.of(7, 30, 90), PxInventoryRemindServiceImpl.parseLevels(null));
        assertEquals("expired", PxInventoryRemindServiceImpl.currentLevel(-1, levels));
        assertEquals("d7", PxInventoryRemindServiceImpl.currentLevel(0, levels));
        assertEquals("d30", PxInventoryRemindServiceImpl.currentLevel(7 + 1, levels));
        assertEquals("d90", PxInventoryRemindServiceImpl.currentLevel(60, levels));
        assertNull(PxInventoryRemindServiceImpl.currentLevel(91, levels));
        assertTrue(PxInventoryRemindServiceImpl.isMoreUrgent("d30", "d90", levels));
        assertTrue(PxInventoryRemindServiceImpl.isMoreUrgent("expired", "d7", levels));
        assertFalse(PxInventoryRemindServiceImpl.isMoreUrgent("d90", "d30", levels));
        assertFalse(PxInventoryRemindServiceImpl.isMoreUrgent("d30", "d30", levels));
        assertTrue(PxInventoryRemindServiceImpl.isMoreUrgent("d90", null, levels));
        assertEquals(LocalDate.of(2027, 1, 1),
                PxInventoryRemindServiceImpl.localDate(java.sql.Date.valueOf("2027-01-01")));
    }
}

package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.mapper.PxBookkeepingRecordMapper;
import com.pnkx.life.mapper.PxGiftIdeaMapper;
import com.pnkx.life.service.IPxCommemorationDayService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** pnkx-life 没有 Mockito 依赖，礼物想法服务的单测放在 pnkx-admin 测试树里。 */
class PxGiftIdeaServiceImplTest {
    private static final String OWNER = "1";

    PxGiftIdeaMapper mapper = mock(PxGiftIdeaMapper.class);
    IPxCommemorationDayService commemorations = mock(IPxCommemorationDayService.class);
    PxBookkeepingRecordMapper records = mock(PxBookkeepingRecordMapper.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    PxGiftIdeaServiceImpl service = new PxGiftIdeaServiceImpl();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "pxGiftIdeaMapper", mapper);
        ReflectionTestUtils.setField(service, "commemorationDayService", commemorations);
        ReflectionTestUtils.setField(service, "bookkeepingRecordMapper", records);
        ReflectionTestUtils.setField(service, "dataPermissionService", permissions);
        when(permissions.canWrite(eq(OWNER), anyString())).thenReturn(true);
    }

    private static PxGiftIdea idea(String name, LocalDate occurrence) {
        PxGiftIdea idea = new PxGiftIdea();
        idea.setName(name);
        idea.setOccurrenceDate(Date.valueOf(occurrence));
        return idea;
    }

    private static PxCommemorationDay day(long id, String owner, boolean deleted) {
        PxCommemorationDay day = new PxCommemorationDay();
        day.setId(id);
        day.setName("妈妈生日");
        day.setCreateBy(owner);
        day.setDelFlag(deleted);
        return day;
    }

    private static PxBookkeepingRecord record(long id, String owner, boolean deleted) {
        PxBookkeepingRecord record = new PxBookkeepingRecord();
        record.setId(id);
        record.setCreateBy(owner);
        record.setDelFlag(deleted);
        return record;
    }

    private String message(Runnable action) {
        try {
            action.run();
        } catch (ServiceException e) {
            return e.getMessage();
        }
        return null;
    }

    @Test
    void insertTrimsFieldsRoundsTheBudgetAndDefaultsTheStatus() {
        PxGiftIdea idea = idea(" 羊绒围巾 ", LocalDate.now().plusDays(10));
        idea.setRecipient(" 妈妈 ");
        idea.setRemark(" ");
        idea.setBudgetAmount(new BigDecimal("300"));
        idea.setCommemorationId(3L);
        when(commemorations.selectPxCommemorationDayById(3L)).thenReturn(day(3, "2", false));
        when(permissions.canWrite("2", "commemoration")).thenReturn(true);
        when(mapper.insertPxGiftIdea(any())).thenReturn(1);

        assertEquals(1, service.insertPxGiftIdea(idea));

        ArgumentCaptor<PxGiftIdea> saved = ArgumentCaptor.forClass(PxGiftIdea.class);
        verify(mapper).insertPxGiftIdea(saved.capture());
        assertEquals("羊绒围巾", saved.getValue().getName());
        assertEquals("妈妈", saved.getValue().getRecipient());
        assertNull(saved.getValue().getRemark());
        assertEquals(new BigDecimal("300.00"), saved.getValue().getBudgetAmount());
        assertEquals("idea", saved.getValue().getStatus());
        // 群组成员的纪念日也可以关联
        verify(permissions).canWrite("2", "commemoration");
    }

    @Test
    void insertRejectsInvalidFields() {
        assertEquals("礼物名称不能为空", message(() -> service.insertPxGiftIdea(idea("  ", LocalDate.now()))));
        assertEquals("礼物名称不能超过100字", message(() -> service.insertPxGiftIdea(idea("礼".repeat(101), LocalDate.now()))));
        assertEquals("请填写赠送日期", message(() -> {
            PxGiftIdea undated = new PxGiftIdea();
            undated.setName("围巾");
            service.insertPxGiftIdea(undated);
        }));
        assertEquals("送予对象不能超过50字", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setRecipient("妈".repeat(51));
            service.insertPxGiftIdea(idea);
        }));
        assertEquals("预算金额不能为负", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setBudgetAmount(new BigDecimal("-1"));
            service.insertPxGiftIdea(idea);
        }));
        assertEquals("预算金额最多两位小数", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setBudgetAmount(new BigDecimal("12.345"));
            service.insertPxGiftIdea(idea);
        }));
        assertEquals("未知的礼物状态", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setStatus("returned");
            service.insertPxGiftIdea(idea);
        }));
        assertEquals("关联的纪念日不存在", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setCommemorationId(9L);
            service.insertPxGiftIdea(idea);
        }));
        PxCommemorationDay removed = day(9, OWNER, true);
        when(commemorations.selectPxCommemorationDayById(9L)).thenReturn(removed);
        assertEquals("关联的纪念日不存在", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setCommemorationId(9L);
            service.insertPxGiftIdea(idea);
        }));
        when(commemorations.selectPxCommemorationDayById(3L)).thenReturn(day(3, "2", false));
        when(permissions.canWrite("2", "commemoration")).thenReturn(false);
        assertEquals("无权关联其他成员的纪念日", message(() -> {
            PxGiftIdea idea = idea("围巾", LocalDate.now());
            idea.setCommemorationId(3L);
            service.insertPxGiftIdea(idea);
        }));
        verify(mapper, never()).insertPxGiftIdea(any());
    }

    @Test
    void updateOverwritesEditableFieldsAndChecksSharedWrite() {
        assertEquals("缺少礼物想法ID", message(() -> service.updatePxGiftIdea(idea("围巾", LocalDate.now()))));
        assertEquals("礼物想法不存在或已被删除", message(() -> {
            PxGiftIdea missing = idea("围巾", LocalDate.now());
            missing.setId(12L);
            service.updatePxGiftIdea(missing);
        }));

        PxGiftIdea before = idea("旧名字", LocalDate.now());
        before.setId(12L);
        before.setCreateBy("2");
        when(mapper.selectPxGiftIdeaById(12L)).thenReturn(before);

        when(permissions.canWrite("2", "gift")).thenReturn(false);
        assertEquals("无权操作其他成员的礼物数据", message(() -> {
            PxGiftIdea edit = idea("围巾", LocalDate.now().plusDays(5));
            edit.setId(12L);
            service.updatePxGiftIdea(edit);
        }));

        when(permissions.canWrite("2", "gift")).thenReturn(true);
        when(mapper.updatePxGiftIdea(any())).thenReturn(1);
        PxGiftIdea edit = idea(" 围巾 ", LocalDate.now().plusDays(5));
        edit.setId(12L);
        edit.setUpdateBy(OWNER);
        assertEquals(1, service.updatePxGiftIdea(edit));
        // 整体覆盖：没带的可选列写回空值，状态不在更新列里
        ArgumentCaptor<PxGiftIdea> saved = ArgumentCaptor.forClass(PxGiftIdea.class);
        verify(mapper).updatePxGiftIdea(saved.capture());
        assertEquals("围巾", saved.getValue().getName());
        assertNull(saved.getValue().getRecipient());
        assertNull(saved.getValue().getCommemorationId());
        assertNull(saved.getValue().getStatus());
        assertNotNull(saved.getValue().getUpdateTime());

        // 删除同样校验协作写权限（上面两次修改已各校验一次）
        when(mapper.deletePxGiftIdeaByIds(any())).thenReturn(1);
        service.deletePxGiftIdeaByIds(new Long[] {12L});
        verify(permissions, times(3)).canWrite("2", "gift");
    }

    @Test
    void updateStatusMovesForwardKeepsTheLinkedRecordAndChecksIt() {
        assertEquals("礼物想法不存在或已被删除", message(() -> service.updateStatus(12L, "decided", null, OWNER)));

        PxGiftIdea before = idea("围巾", LocalDate.now());
        before.setId(12L);
        before.setCreateBy(OWNER);
        before.setStatus("idea");
        when(mapper.selectPxGiftIdeaById(12L)).thenReturn(before);
        when(mapper.updateStatus(anyLong(), anyString(), any(), anyString(), any())).thenReturn(1);

        assertEquals("未知的礼物状态", message(() -> service.updateStatus(12L, "returned", null, OWNER)));
        assertEquals("礼物状态只能向后推进（想法 → 已定 → 已购买 → 已送出）", message(() -> service.updateStatus(12L, "idea", null, OWNER)));

        // 允许跨级；没传记账单时沿用已关联的那一笔
        before.setBookkeepingRecordId(77L);
        assertEquals(1, service.updateStatus(12L, "given", null, OWNER));
        verify(mapper).updateStatus(eq(12L), eq("given"), eq(77L), eq(OWNER), any());

        // 关联的账单必须存在、未删除且在可协作范围内
        assertEquals("关联的账单不存在", message(() -> service.updateStatus(12L, "given", 88L, OWNER)));
        when(records.selectPxBookkeepingRecordById(88L)).thenReturn(record(88, OWNER, true));
        assertEquals("关联的账单不存在", message(() -> service.updateStatus(12L, "given", 88L, OWNER)));
        when(records.selectPxBookkeepingRecordById(88L)).thenReturn(record(88, "2", false));
        when(permissions.canWrite("2", "bookkeeping")).thenReturn(false);
        assertEquals("无权关联其他成员的账单", message(() -> service.updateStatus(12L, "given", 88L, OWNER)));
        verify(mapper, times(1)).updateStatus(anyLong(), anyString(), any(), anyString(), any());

        when(permissions.canWrite("2", "bookkeeping")).thenReturn(true);
        assertEquals(1, service.updateStatus(12L, "given", 88L, OWNER));
        verify(mapper).updateStatus(eq(12L), eq("given"), eq(88L), eq(OWNER), any());
    }

    @Test
    void ownedIdeasPresetTheirOwnScope() {
        PxGiftIdea found = idea("围巾", LocalDate.now());
        when(mapper.selectPxGiftIdeaList(any())).thenReturn(List.of(found));

        assertEquals(List.of(found), service.selectOwnedIdeas(OWNER));
        assertThrows(ServiceException.class, () -> service.selectOwnedIdeas(""));
        ArgumentCaptor<PxGiftIdea> query = ArgumentCaptor.forClass(PxGiftIdea.class);
        verify(mapper).selectPxGiftIdeaList(query.capture());
        assertEquals(OWNER, query.getValue().getCreateBy());
        assertEquals(false, query.getValue().getParams().get("scopeAll"));
        assertEquals(List.of(1L), query.getValue().getParams().get("scopeUserIds"));
    }
}

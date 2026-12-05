package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.mapper.PxMedicineMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** pnkx-life 没有 Mockito 依赖，药品服务的单测放在 pnkx-admin 测试树里。 */
class PxMedicineServiceImplTest {
    private static final String USER = "7";

    PxMedicineMapper mapper = mock(PxMedicineMapper.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    PxMedicineServiceImpl service = new PxMedicineServiceImpl();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "pxMedicineMapper", mapper);
        ReflectionTestUtils.setField(service, "dataPermissionService", permissions);
        when(permissions.canWrite(anyString(), anyString())).thenReturn(true);
    }

    private static PxMedicine existing(long id, String owner, LocalDate expiry) {
        PxMedicine row = new PxMedicine();
        row.setId(id);
        row.setCreateBy(owner);
        row.setExpiryDate(Date.valueOf(expiry));
        return row;
    }

    @Test
    void batchUpdateStampsUpdateByOnEveryRowAndReturnsChangedCount() {
        when(mapper.selectPxMedicineById(1L)).thenReturn(existing(1L, USER, LocalDate.of(2026, 6, 1)));
        when(mapper.selectPxMedicineById(2L)).thenReturn(existing(2L, "8", LocalDate.of(2027, 1, 1)));
        when(mapper.updatePxMedicine(any())).thenReturn(1);

        PxMedicine edit1 = new PxMedicine();
        edit1.setId(1L);
        edit1.setLocation("cabinet");
        PxMedicine edit2 = new PxMedicine();
        edit2.setId(2L);
        edit2.setLocation("drawer");

        int changed = service.updatePxMedicines(List.of(edit1, edit2), USER);

        assertEquals(2, changed);
        ArgumentCaptor<PxMedicine> saved = ArgumentCaptor.forClass(PxMedicine.class);
        verify(mapper, times(2)).updatePxMedicine(saved.capture());
        saved.getAllValues().forEach(row -> {
            assertEquals(USER, row.getUpdateBy());
            assertNotNull(row.getUpdateTime());
        });
        verify(permissions).canWrite(USER, "medicine");
        verify(permissions).canWrite("8", "medicine");
    }

    @Test
    void batchUpdateResetsRemindStageWhenExpiryChanges() {
        when(mapper.selectPxMedicineById(1L)).thenReturn(existing(1L, USER, LocalDate.of(2026, 1, 1)));
        when(mapper.selectPxMedicineById(2L)).thenReturn(existing(2L, USER, LocalDate.of(2026, 3, 15)));
        when(mapper.updatePxMedicine(any())).thenReturn(1);

        PxMedicine edit1 = new PxMedicine();
        edit1.setId(1L);
        edit1.setExpiryDate(Date.valueOf(LocalDate.of(2027, 1, 1)));
        PxMedicine edit2 = new PxMedicine();
        edit2.setId(2L);
        edit2.setExpiryDate(Date.valueOf(LocalDate.of(2026, 3, 15)));
        edit2.setLocation("drawer");

        service.updatePxMedicines(List.of(edit1, edit2), USER);

        verify(mapper).updateRemindStage(1L, null);
        verify(mapper, never()).updateRemindStage(eq(2L), any());
    }

    @Test
    void batchUpdateAbortsWhenAnyRowIsMissingOrForbidden() {
        when(mapper.selectPxMedicineById(1L)).thenReturn(existing(1L, USER, LocalDate.of(2026, 6, 1)));

        PxMedicine edit1 = new PxMedicine();
        edit1.setId(1L);
        edit1.setLocation("cabinet");
        PxMedicine edit2 = new PxMedicine();
        edit2.setId(2L);
        edit2.setLocation("drawer");

        // 一条不存在即整体失败，已处理行由事务回滚保证不落库
        ServiceException missing = assertThrows(ServiceException.class,
                () -> service.updatePxMedicines(List.of(edit1, edit2), USER));
        assertEquals("药品不存在或已被删除", missing.getMessage());

        // 无协作写权限同样整体失败
        when(mapper.selectPxMedicineById(2L)).thenReturn(existing(2L, "8", LocalDate.of(2027, 1, 1)));
        when(permissions.canWrite("8", "medicine")).thenReturn(false);
        ServiceException denied = assertThrows(ServiceException.class,
                () -> service.updatePxMedicines(List.of(edit1, edit2), USER));
        assertEquals("无权操作其他成员的药品数据", denied.getMessage());
    }
}

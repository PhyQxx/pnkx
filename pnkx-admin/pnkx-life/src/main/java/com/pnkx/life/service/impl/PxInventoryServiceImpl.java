package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.mapper.PxInventoryItemMapper;
import com.pnkx.life.service.IPxInventoryFlowService;
import com.pnkx.life.service.IPxInventoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 家庭库存-库存项Service业务层处理
 * <p>
 * 数据权限同药箱：列表/统计/日历按「本人+群组成员」过滤；写操作校验协作写权限。
 * 库存不在本层维护——只由库存流水事务驱动（见 PxInventoryFlowServiceImpl）。
 *
 * @author PHY
 */
@Service
public class PxInventoryServiceImpl implements IPxInventoryService {

    /** 与 px_inventory_item 列宽一致 */
    static final int NAME_MAX = 100;
    static final int UNIT_MAX = 20;
    static final int REMARK_MAX = 500;

    @Resource
    private PxInventoryItemMapper pxInventoryItemMapper;
    @Resource
    private DataPermissionService dataPermissionService;
    @Resource
    private IPxInventoryFlowService pxInventoryFlowService;

    @Override
    public PxInventoryItem selectPxInventoryItemById(Long id) {
        return pxInventoryItemMapper.selectPxInventoryItemById(id);
    }

    @Override
    @DataScopeSelf(module = "inventory")
    public List<PxInventoryItem> selectPxInventoryItemList(PxInventoryItem pxInventoryItem) {
        return pxInventoryItemMapper.selectPxInventoryItemList(pxInventoryItem);
    }

    @Override
    public List<PxInventoryItem> selectOwnedItems(String owner) {
        if (StringUtils.isEmpty(owner)) {
            throw new ServiceException("请先登录");
        }
        PxInventoryItem query = new PxInventoryItem();
        query.setCreateBy(owner);
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(Long.valueOf(owner)));
        return pxInventoryItemMapper.selectPxInventoryItemList(query);
    }

    @Override
    @DataScopeSelf(module = "inventory")
    public Map<String, Object> selectOverview(PxInventoryItem pxInventoryItem) {
        Map<String, Object> raw = pxInventoryItemMapper.selectOverview(pxInventoryItem);
        Map<String, Object> result = new HashMap<>();
        if (raw != null) {
            result.putAll(raw);
        } else {
            result.put("totalCount", 0);
            result.put("expiring30Count", 0);
            result.put("expiredCount", 0);
            result.put("lowStockCount", 0);
        }
        return result;
    }

    @Override
    @DataScopeSelf(module = "inventory")
    public List<PxInventoryItem> selectExpiryCalendar(PxInventoryItem pxInventoryItem) {
        return pxInventoryItemMapper.selectExpiryCalendar(pxInventoryItem);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertPxInventoryItem(PxInventoryItem pxInventoryItem) {
        String name = requireName(pxInventoryItem.getName());
        pxInventoryItem.setName(name);
        pxInventoryItem.setUnit(optional(pxInventoryItem.getUnit(), UNIT_MAX, "单位"));
        if (pxInventoryItem.getLowStockThreshold() == null || pxInventoryItem.getLowStockThreshold().signum() < 0) {
            pxInventoryItem.setLowStockThreshold(java.math.BigDecimal.ZERO);
        }
        // 新建先登记档案（库存为 0）；填了初始库存就补一条盘点流水，库存始终由流水驱动
        java.math.BigDecimal initialStock = pxInventoryItem.getCurrentStock();
        pxInventoryItem.setCurrentStock(java.math.BigDecimal.ZERO);
        if (StringUtils.isEmpty(pxInventoryItem.getStatus())) {
            pxInventoryItem.setStatus("0");
        }
        pxInventoryItem.setCreateTime(DateUtils.getNowDate());
        int rows = pxInventoryItemMapper.insertPxInventoryItem(pxInventoryItem);
        if (rows > 0 && initialStock != null && initialStock.signum() > 0) {
            PxInventoryFlow initial = new PxInventoryFlow();
            initial.setItemId(pxInventoryItem.getId());
            initial.setType("adjust");
            initial.setQuantity(initialStock);
            initial.setSourceType(PxInventoryFlowServiceImpl.SOURCE_MANUAL);
            initial.setRemark("初始库存");
            initial.setCreateBy(pxInventoryItem.getCreateBy());
            pxInventoryFlowService.insertPxInventoryFlow(initial);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updatePxInventoryItem(PxInventoryItem pxInventoryItem) {
        if (pxInventoryItem.getId() == null) {
            throw new ServiceException("缺少库存项ID");
        }
        PxInventoryItem before = pxInventoryItemMapper.selectPxInventoryItemById(pxInventoryItem.getId());
        if (before == null) {
            throw new ServiceException("库存项不存在或已被删除");
        }
        requireSharedWrite(before.getCreateBy());
        if (pxInventoryItem.getName() != null) {
            pxInventoryItem.setName(requireName(pxInventoryItem.getName()));
        }
        pxInventoryItem.setUnit(optional(pxInventoryItem.getUnit(), UNIT_MAX, "单位"));
        // 效期被改动后，已触发的效期提醒级别不再可信，重置后按新效期重新分级
        boolean expiryChanged = pxInventoryItem.getExpiryDate() != null
                && !Objects.equals(before.getExpiryDate(), pxInventoryItem.getExpiryDate());
        boolean expiryCleared = Boolean.TRUE.equals(pxInventoryItem.getClearExpiry()) && before.getExpiryDate() != null;
        pxInventoryItem.setUpdateTime(DateUtils.getNowDate());
        int rows = pxInventoryItemMapper.updatePxInventoryItem(pxInventoryItem);
        if (rows > 0 && expiryCleared) {
            pxInventoryItemMapper.clearExpiryDate(pxInventoryItem.getId());
        }
        if (rows > 0 && (expiryChanged || expiryCleared)) {
            pxInventoryItemMapper.updateRemindStage(pxInventoryItem.getId(), null);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deletePxInventoryItemByIds(Long[] ids) {
        for (Long id : ids) {
            PxInventoryItem before = pxInventoryItemMapper.selectPxInventoryItemById(id);
            if (before != null) {
                requireSharedWrite(before.getCreateBy());
            }
        }
        return pxInventoryItemMapper.deletePxInventoryItemByIds(ids);
    }

    /**
     * 群组协作写权限校验（管理员/本人/同群组可写），同药箱 requireSharedWrite 语义
     */
    private void requireSharedWrite(String ownerId) {
        if (!dataPermissionService.canWrite(ownerId, "inventory")) {
            throw new ServiceException("无权操作其他成员的库存数据");
        }
    }

    private static String requireName(String name) {
        if (StringUtils.isEmpty(name) || name.isBlank()) {
            throw new ServiceException("物品名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > NAME_MAX) {
            throw new ServiceException("物品名称不能超过" + NAME_MAX + "字");
        }
        return trimmed;
    }

    private static String optional(String value, int max, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new ServiceException(label + "不能超过" + max + "字");
        }
        return trimmed;
    }
}

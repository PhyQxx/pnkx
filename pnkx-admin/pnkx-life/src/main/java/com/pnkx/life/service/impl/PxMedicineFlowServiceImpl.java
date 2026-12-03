package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.domain.po.PxMedicineFlow;
import com.pnkx.life.mapper.PxMedicineFlowMapper;
import com.pnkx.life.mapper.PxMedicineMapper;
import com.pnkx.life.service.IPxMedicineFlowService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 家庭药箱-库存流水Service业务层处理
 * <p>
 * 库存由流水驱动：流水是唯一事实来源，档案上的 current_stock 是同一事务内同步维护的冗余列。
 * 流水不可删除，纠错一律通过 adjust 盘点校正流水（重算合计）。
 *
 * @author phy
 * @date 2026/12/03
 */
@Service
public class PxMedicineFlowServiceImpl implements IPxMedicineFlowService {

    private static final Set<String> VALID_TYPES = new HashSet<>(Arrays.asList("purchase", "use", "dispose", "adjust"));

    @Resource
    private PxMedicineFlowMapper pxMedicineFlowMapper;
    @Resource
    private PxMedicineMapper pxMedicineMapper;
    @Resource
    private DataPermissionService dataPermissionService;

    @Override
    @DataScopeSelf(module = "medicine")
    public List<PxMedicineFlow> selectPxMedicineFlowList(PxMedicineFlow pxMedicineFlow) {
        return pxMedicineFlowMapper.selectPxMedicineFlowList(pxMedicineFlow);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertPxMedicineFlow(PxMedicineFlow flow) {
        if (flow.getMedicineId() == null) {
            throw new ServiceException("缺少药品ID");
        }
        if (flow.getType() == null || !VALID_TYPES.contains(flow.getType())) {
            throw new ServiceException("流水类型无效，仅支持 purchase/use/dispose/adjust");
        }
        if (flow.getQuantity() == null || flow.getQuantity() == 0) {
            throw new ServiceException("变动数量不能为0");
        }
        PxMedicine medicine = pxMedicineMapper.selectPxMedicineById(flow.getMedicineId());
        if (medicine == null) {
            throw new ServiceException("药品不存在或已被删除");
        }
        if (!canAccess(medicine.getCreateBy())) {
            throw new ServiceException("无权记录该药品的流水");
        }
        if (flow.getFlowTime() == null) {
            flow.setFlowTime(DateUtils.getNowDate());
        }
        flow.setCreateTime(DateUtils.getNowDate());

        int quantity = flow.getQuantity();
        switch (flow.getType()) {
            case "purchase":
                // 购入恒为正
                quantity = Math.abs(quantity);
                break;
            case "use":
            case "dispose":
                // 取用/报废恒为负
                quantity = -Math.abs(quantity);
                break;
            case "adjust":
                // 校正：quantity 传目标库存，差值在下方以流水合计计算
                break;
            default:
                throw new ServiceException("流水类型无效");
        }
        flow.setQuantity(quantity);

        int newStock;
        if ("adjust".equals(flow.getType())) {
            // 校正：该流水的 quantity 即「校正到多少」的差值=目标值-当前流水合计。
            // 前端传目标库存更直观：quantity 传目标库存，差值在此计算。
            int flowSum = pxMedicineFlowMapper.sumQuantity(medicine.getId());
            newStock = quantity;
            flow.setQuantity(quantity - flowSum);
        } else {
            int current = medicine.getCurrentStock() == null ? 0 : medicine.getCurrentStock();
            newStock = current + quantity;
            if (quantity < 0 && newStock < 0) {
                throw new ServiceException("库存不足：当前 " + current + "，请求变动 " + quantity);
            }
        }
        if (flow.getQuantity() == 0 && !"adjust".equals(flow.getType())) {
            throw new ServiceException("变动数量不能为0");
        }

        pxMedicineFlowMapper.insertPxMedicineFlow(flow);
        pxMedicineMapper.updateCurrentStock(medicine.getId(), newStock);
        return newStock;
    }

    private boolean canAccess(String ownerCreateBy) {
        List<Long> visible = dataPermissionService.getVisibleUserIds("medicine");
        if (visible == null) {
            return true;
        }
        if (ownerCreateBy == null) {
            return true;
        }
        Long ownerId;
        try {
            ownerId = Long.valueOf(ownerCreateBy);
        } catch (NumberFormatException e) {
            return false;
        }
        return visible.stream().anyMatch(uid -> Objects.equals(uid, ownerId));
    }
}

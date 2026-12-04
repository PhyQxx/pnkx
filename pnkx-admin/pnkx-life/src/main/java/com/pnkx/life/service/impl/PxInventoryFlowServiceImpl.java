package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.domain.po.PxShoppingItem;
import com.pnkx.life.mapper.PxInventoryFlowMapper;
import com.pnkx.life.mapper.PxInventoryItemMapper;
import com.pnkx.life.service.IPxInventoryFlowService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 家庭库存-库存流水Service业务层处理
 * <p>
 * 库存由流水驱动：流水是唯一事实来源，库存项上的 current_stock 是同一事务内同步维护的冗余列。
 * 流水不可删除，纠错一律通过 adjust 盘点校正流水（重算合计）。
 * 与药箱的差异：数量是两位小数；写流水前锁定库存项，同一物品的流水串行执行；
 * 另提供购物结算入库（按名称匹配本人库存项）。
 *
 * @author PHY
 */
@Service
public class PxInventoryFlowServiceImpl implements IPxInventoryFlowService {

    /** px_inventory_flow.quantity 是 DECIMAL(10,2)：整数部分最多 8 位 */
    static final int QUANTITY_INTEGER_DIGITS = 8;
    static final Set<String> VALID_TYPES = Set.of("purchase", "use", "dispose", "adjust");
    static final String SOURCE_MANUAL = "manual";
    static final String SOURCE_SHOPPING = "shopping_batch";
    static final String SOURCE_AI = "ai";
    /** 购物条目的数量是自由文本（如“2盒”“500g”）：取开头的数字与紧随的单位 */
    private static final Pattern LEADING_QUANTITY = Pattern.compile("^\\s*(\\d+(?:\\.\\d+)?)\\s*(\\p{L}{0,10})");

    @Resource
    private PxInventoryFlowMapper pxInventoryFlowMapper;
    @Resource
    private PxInventoryItemMapper pxInventoryItemMapper;
    @Resource
    private DataPermissionService dataPermissionService;

    @Override
    @DataScopeSelf(module = "inventory")
    public List<PxInventoryFlow> selectPxInventoryFlowList(PxInventoryFlow pxInventoryFlow) {
        return pxInventoryFlowMapper.selectPxInventoryFlowList(pxInventoryFlow);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal insertPxInventoryFlow(PxInventoryFlow flow) {
        if (flow.getItemId() == null) {
            throw new ServiceException("缺少库存项ID");
        }
        if (flow.getType() == null || !VALID_TYPES.contains(flow.getType())) {
            throw new ServiceException("流水类型无效，仅支持 purchase/use/dispose/adjust");
        }
        BigDecimal quantity = normalized(flow.getQuantity());
        switch (flow.getType()) {
            case "purchase" -> quantity = quantity.abs();
            case "use", "dispose" -> quantity = quantity.abs().negate();
            // adjust：quantity 传目标库存，差值在下方以流水合计计算
            case "adjust" -> {
                if (quantity.signum() < 0) throw new ServiceException("目标库存不能为负");
            }
            default -> throw new ServiceException("流水类型无效");
        }
        if (quantity.signum() == 0 && !"adjust".equals(flow.getType())) {
            throw new ServiceException("变动数量不能为0");
        }

        // 锁定库存项：同一物品的流水串行写入，库存与流水始终一致
        PxInventoryItem item = pxInventoryItemMapper.selectPxInventoryItemForUpdate(flow.getItemId());
        if (item == null) {
            throw new ServiceException("库存项不存在或已被删除");
        }
        if (!dataPermissionService.canWrite(item.getCreateBy(), "inventory")) {
            throw new ServiceException("无权记录该物品的流水");
        }
        BigDecimal newStock;
        if ("adjust".equals(flow.getType())) {
            BigDecimal flowSum = pxInventoryFlowMapper.sumQuantity(item.getId());
            BigDecimal diff = quantity.subtract(flowSum);
            if (diff.signum() == 0) {
                throw new ServiceException("库存已经是 " + plain(quantity) + "，无需校正");
            }
            flow.setQuantity(diff);
            newStock = quantity;
        } else {
            BigDecimal current = item.getCurrentStock() == null ? BigDecimal.ZERO : item.getCurrentStock();
            newStock = current.add(quantity);
            if (newStock.signum() < 0) {
                throw new ServiceException("库存不足：当前 " + plain(current) + "，请求变动 " + plain(quantity));
            }
            // 流水记规范化后的带符号数量（购入为正、取用/丢弃为负）
            flow.setQuantity(quantity);
        }
        if (flow.getFlowTime() == null) {
            flow.setFlowTime(DateUtils.getNowDate());
        }
        if (flow.getSourceType() == null || flow.getSourceType().isBlank()) {
            flow.setSourceType(SOURCE_MANUAL);
        }
        flow.setCreateTime(DateUtils.getNowDate());
        pxInventoryFlowMapper.insertPxInventoryFlow(flow);
        pxInventoryItemMapper.updateCurrentStock(item.getId(), newStock);
        return newStock;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> stockInFromShopping(String user, Long batchId, List<PxShoppingItem> purchased) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        int stocked = 0;
        // 本人已有的库存项按归一化名称索引：先命中的优先（状态正常的排在前面）
        Map<String, PxInventoryItem> owned = new LinkedHashMap<>();
        for (PxInventoryItem item : ownedItems(user)) {
            owned.putIfAbsent(nameKey(item.getName()), item);
        }
        for (PxShoppingItem shopping : purchased) {
            String name = shopping.getName() == null ? "" : shopping.getName().trim();
            if (name.isEmpty()) {
                continue;
            }
            ParsedQuantity parsed = parseQuantity(shopping.getQuantity());
            // 数量写不出数字（如“一袋”）按 1 计
            BigDecimal quantity = parsed.value() == null ? BigDecimal.ONE : parsed.value();
            PxInventoryItem target = owned.get(nameKey(name));
            if (quantity.signum() <= 0) {
                skipped.add(name);
                continue;
            }
            if (target != null) {
                // 已有库存项带着自己的单位：购物数量写了别的单位（如 500g 对“盒”）时不猜换算，跳过并提示
                if (target.getUnit() != null && !target.getUnit().isBlank()
                        && parsed.unit() != null && !parsed.unit().equals(target.getUnit().trim())) {
                    skipped.add(name);
                    continue;
                }
            } else {
                target = newItem(name, parsed.unit(), user);
                owned.put(nameKey(name), target);
            }
            PxInventoryFlow flow = new PxInventoryFlow();
            flow.setItemId(target.getId());
            flow.setType("purchase");
            flow.setQuantity(quantity);
            flow.setSourceType(SOURCE_SHOPPING);
            flow.setSourceId(batchId);
            flow.setRemark("购物结算入库");
            flow.setCreateBy(user);
            insertPxInventoryFlow(flow);
            stocked++;
        }
        result.put("stockedIn", stocked);
        result.put("skipped", skipped);
        return result;
    }

    /** 新建库存项档案（库存仍为 0，数量由首条流水写入） */
    private PxInventoryItem newItem(String name, String unit, String user) {
        PxInventoryItem item = new PxInventoryItem();
        item.setName(name.length() > 100 ? name.substring(0, 100) : name);
        item.setUnit(unit == null || unit.isBlank() || unit.length() > 20 ? null : unit);
        item.setCurrentStock(BigDecimal.ZERO);
        item.setLowStockThreshold(BigDecimal.ZERO);
        item.setStatus("0");
        item.setCreateBy(user);
        item.setCreateTime(DateUtils.getNowDate());
        if (pxInventoryItemMapper.insertPxInventoryItem(item) != 1 || item.getId() == null) {
            throw new ServiceException("库存项写入失败：" + name);
        }
        return item;
    }

    private List<PxInventoryItem> ownedItems(String user) {
        PxInventoryItem query = new PxInventoryItem();
        query.setStatus("0");
        query.setCreateBy(user);
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(Long.valueOf(user)));
        // 未停用的排在前面：同名时有多个时优先归入在用的
        return pxInventoryItemMapper.selectPxInventoryItemList(query);
    }

    /** 名称归一（同购物清单 group_key 思路）：NFKC、去空白、忽略大小写 */
    public static String nameKey(String name) {
        return name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFKC)
                .replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** “2盒”“500g”“1.5 袋”→ (数量, 单位)；写不出数字时数量为 null */
    static ParsedQuantity parseQuantity(String text) {
        if (text == null || text.isBlank()) {
            return new ParsedQuantity(null, null);
        }
        Matcher matcher = LEADING_QUANTITY.matcher(Normalizer.normalize(text.trim(), Normalizer.Form.NFKC));
        if (!matcher.find()) {
            return new ParsedQuantity(null, null);
        }
        BigDecimal value;
        try {
            value = normalized(new BigDecimal(matcher.group(1)));
        } catch (ArithmeticException | NumberFormatException e) {
            return new ParsedQuantity(null, null);
        }
        String unit = matcher.group(2);
        return new ParsedQuantity(value, unit == null || unit.isBlank() ? null : unit.trim());
    }

    /** 两位小数；超出 DECIMAL(10,2) 范围视为无效 */
    static BigDecimal normalized(BigDecimal value) {
        if (value == null) {
            throw new ServiceException("变动数量不能为空");
        }
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP);
        if (scaled.precision() - scaled.scale() > QUANTITY_INTEGER_DIGITS) {
            throw new ServiceException("数量过大，最多 " + QUANTITY_INTEGER_DIGITS + " 位整数");
        }
        return scaled;
    }

    /** 展示用：去掉无意义的末尾 0（2.00 → 2，0.50 → 0.5） */
    public static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    record ParsedQuantity(BigDecimal value, String unit) {}
}

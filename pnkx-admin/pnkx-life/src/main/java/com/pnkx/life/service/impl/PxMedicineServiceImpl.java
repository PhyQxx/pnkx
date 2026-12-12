package com.pnkx.life.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.domain.po.PxMedicineCatalog;
import com.pnkx.life.mapper.PxMedicineCatalogMapper;
import com.pnkx.life.mapper.PxMedicineMapper;
import com.pnkx.life.service.IPxMedicineService;
import com.pnkx.system.service.ISysConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 家庭药箱-药品档案Service业务层处理
 * <p>
 * 数据权限同待办：列表/统计/日历按「本人+群组成员」过滤；写操作校验协作写权限。
 * 库存不在本层维护——只由库存流水事务驱动（见 PxMedicineFlowServiceImpl）。
 *
 * @author phy
 * @date 2026/12/03
 */
@Service
public class PxMedicineServiceImpl implements IPxMedicineService {

    private static final Logger log = LoggerFactory.getLogger(PxMedicineServiceImpl.class);

    /** 在线条码查询超时（毫秒） */
    private static final int LOOKUP_TIMEOUT_MS = 5000;

    @Resource
    private PxMedicineMapper pxMedicineMapper;
    @Resource
    private PxMedicineCatalogMapper pxMedicineCatalogMapper;
    @Resource
    private DataPermissionService dataPermissionService;
    @Resource
    private ISysConfigService sysConfigService;

    @Override
    public PxMedicine selectPxMedicineById(Long id) {
        return pxMedicineMapper.selectPxMedicineById(id);
    }

    @Override
    public PxMedicine selectPxMedicineByBarcode(String barcode) {
        return pxMedicineMapper.selectPxMedicineByBarcode(barcode);
    }

    @Override
    public Map<String, Object> lookupBarcode(String barcode) {
        if (StringUtils.isEmpty(barcode)) {
            return null;
        }
        // 1. NMPA 本地目录
        PxMedicineCatalog catalog = pxMedicineCatalogMapper.selectByBarcode(barcode);
        if (catalog != null) {
            return catalogToMap(catalog);
        }
        // 2. 在线条码API兜底（未配置则跳过）
        Map<String, Object> online = lookupOnline(barcode);
        if (online != null) {
            // 命中结果缓存进本地目录，下次直接走本地
            try {
                PxMedicineCatalog cache = new PxMedicineCatalog();
                cache.setBarcode(barcode);
                cache.setName(String.valueOf(online.get("name")));
                cache.setSpec((String) online.get("spec"));
                cache.setManufacturer((String) online.get("manufacturer"));
                cache.setApprovalNo((String) online.get("approvalNo"));
                cache.setSource("api");
                cache.setCreateTime(DateUtils.getNowDate());
                pxMedicineCatalogMapper.insertOrUpdate(cache);
            } catch (Exception e) {
                log.warn("在线条码查询结果缓存失败 barcode={}", barcode, e);
            }
            return online;
        }
        // 3. 都未命中：仅存条码
        return null;
    }

    /**
     * 调用配置的在线条码查询接口（URL 模板含 {barcode} 占位符）。
     * 返回 name/spec/manufacturer/approvalNo，失败或未配置返回 null。
     */
    private Map<String, Object> lookupOnline(String barcode) {
        String template = sysConfigService.selectConfigByKey("sys.medicine.lookup.api");
        if (StringUtils.isEmpty(template) || !template.contains("{barcode}")) {
            return null;
        }
        String urlStr = template.replace("{barcode}", urlEncode(barcode));
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(urlStr).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(LOOKUP_TIMEOUT_MS);
            connection.setReadTimeout(LOOKUP_TIMEOUT_MS);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                log.warn("在线条码查询失败 barcode={} http={}", barcode, code);
                return null;
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    body.append(line);
                }
            }
            JSONObject json = JSONObject.parseObject(body.toString());
            if (json == null) {
                return null;
            }
            JSONObject data = pickDataObject(json);
            String name = firstNotEmpty(data,
                    "name", "product_name", "药品名称", "商品名", "title", "goodsName", "goods_name");
            if (StringUtils.isEmpty(name)) {
                return null;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("barcode", barcode);
            result.put("name", name);
            result.put("spec", firstNotEmpty(data, "spec", "规格", "packing", "quantity", "specification"));
            result.put("manufacturer", firstNotEmpty(data,
                    "manufacturer", "manufacturer_name", "brands", "brand", "生产厂家", "厂家", "producer"));
            result.put("approvalNo", firstNotEmpty(data,
                    "approvalNo", "approval_no", "批准文号", "licensenum", "license_num"));
            result.put("dosageForm", firstNotEmpty(data, "dosageForm", "dosage_form", "剂型"));
            result.put("source", "api");
            return result;
        } catch (Exception e) {
            log.warn("在线条码查询异常 barcode={}: {}", barcode, e.getMessage());
            return null;
        }
    }

    /**
     * 在线 API 响应结构不一：数据可能在顶层，也可能嵌在 result（极速数据）、
     * data（通用模板）、product（Open Food Facts）子对象中，逐层找首个含名称字段的。
     */
    private JSONObject pickDataObject(JSONObject json) {
        JSONObject[] candidates = {json,
                json.getJSONObject("result"), json.getJSONObject("data"), json.getJSONObject("product")};
        for (JSONObject candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String name = firstNotEmpty(candidate,
                    "name", "product_name", "药品名称", "商品名", "title", "goodsName", "goods_name");
            if (StringUtils.isNotEmpty(name)) {
                return candidate;
            }
        }
        return json;
    }

    private String firstNotEmpty(JSONObject json, String... keys) {
        for (String key : keys) {
            String value = json.getString(key);
            if (StringUtils.isNotEmpty(value)) {
                return value;
            }
        }
        return null;
    }

    private String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private Map<String, Object> catalogToMap(PxMedicineCatalog catalog) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("barcode", catalog.getBarcode());
        map.put("name", catalog.getName());
        map.put("spec", catalog.getSpec());
        map.put("manufacturer", catalog.getManufacturer());
        map.put("approvalNo", catalog.getApprovalNo());
        map.put("dosageForm", catalog.getDosageForm());
        map.put("source", catalog.getSource());
        return map;
    }

    @Override
    @DataScopeSelf(module = "medicine")
    public List<PxMedicine> selectPxMedicineList(PxMedicine pxMedicine) {
        return pxMedicineMapper.selectPxMedicineList(pxMedicine);
    }

    @Override
    @DataScopeSelf(module = "medicine")
    public Map<String, Object> selectOverview(PxMedicine pxMedicine) {
        Map<String, Object> raw = pxMedicineMapper.selectOverview(pxMedicine);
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
    @DataScopeSelf(module = "medicine")
    public List<PxMedicine> selectExpiryCalendar(PxMedicine pxMedicine) {
        return pxMedicineMapper.selectExpiryCalendar(pxMedicine);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertPxMedicine(PxMedicine pxMedicine) {
        if (StringUtils.isEmpty(pxMedicine.getName())) {
            throw new ServiceException("药品名称不能为空");
        }
        if (pxMedicine.getExpiryDate() == null) {
            throw new ServiceException("效期至不能为空");
        }
        if (StringUtils.isNotEmpty(pxMedicine.getBarcode())) {
            PxMedicine existing = pxMedicineMapper.selectPxMedicineByBarcode(pxMedicine.getBarcode());
            if (existing != null) {
                throw new ServiceException("条码 " + pxMedicine.getBarcode() + " 已存在：" + existing.getName());
            }
        }
        pxMedicine.setCreateTime(DateUtils.getNowDate());
        return pxMedicineMapper.insertPxMedicine(pxMedicine);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updatePxMedicine(PxMedicine pxMedicine) {
        if (pxMedicine.getId() == null) {
            throw new ServiceException("缺少药品ID");
        }
        PxMedicine before = pxMedicineMapper.selectPxMedicineById(pxMedicine.getId());
        if (before == null) {
            throw new ServiceException("药品不存在或已被删除");
        }
        requireSharedWrite(before.getCreateBy());
        if (StringUtils.isNotEmpty(pxMedicine.getBarcode())
                && !Objects.equals(before.getBarcode(), pxMedicine.getBarcode())) {
            PxMedicine existing = pxMedicineMapper.selectPxMedicineByBarcode(pxMedicine.getBarcode());
            if (existing != null && !Objects.equals(existing.getId(), pxMedicine.getId())) {
                throw new ServiceException("条码 " + pxMedicine.getBarcode() + " 已被「" + existing.getName() + "」占用");
            }
        }
        // 效期被改动后，已触发的效期提醒级别不再可信，重置后按新效期重新分级
        boolean expiryChanged = pxMedicine.getExpiryDate() != null
                && !Objects.equals(before.getExpiryDate(), pxMedicine.getExpiryDate());
        pxMedicine.setUpdateTime(DateUtils.getNowDate());
        int rows = pxMedicineMapper.updatePxMedicine(pxMedicine);
        if (rows > 0 && expiryChanged) {
            pxMedicineMapper.updateRemindStage(pxMedicine.getId(), null);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updatePxMedicines(List<PxMedicine> rows, String updateBy) {
        int changed = 0;
        for (PxMedicine row : rows) {
            row.setUpdateBy(updateBy);
            changed += updatePxMedicine(row);
        }
        return changed;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deletePxMedicineByIds(Long[] ids) {
        for (Long id : ids) {
            PxMedicine before = pxMedicineMapper.selectPxMedicineById(id);
            if (before != null) {
                requireSharedWrite(before.getCreateBy());
            }
        }
        return pxMedicineMapper.deletePxMedicineByIds(ids);
    }

    /**
     * 群组协作写权限校验（管理员/本人/同群组可写），同待办 requireSharedWrite 语义
     */
    private void requireSharedWrite(String ownerId) {
        if (!dataPermissionService.canWrite(ownerId, "medicine")) {
            throw new ServiceException("无权操作其他成员的药品数据");
        }
    }

    @Override
    public List<Map<String, Object>> selectMemberOptions() {
        List<Map<String, Object>> options = pxMedicineMapper.selectMemberOptions();
        String currentId = com.pnkx.common.utils.SecurityUtils.getUserId();
        boolean containsCurrent = options.stream()
                .anyMatch(option -> Objects.equals(String.valueOf(option.get("userId")), currentId));
        if (!containsCurrent) {
            Map<String, Object> self = new LinkedHashMap<>();
            self.put("userId", currentId);
            self.put("nickName", "我");
            options.add(self);
        }
        return options;
    }
}

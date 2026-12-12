package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.ExcelUtil;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/bookkeeping/record")
public class PxBookkeepingRecordController extends BaseController {
    @Resource
    private IPxBookkeepingRecordService pxBookkeepingRecordService;

    @Resource
    private com.pnkx.web.service.report.AgentAnalysisApplicationService agentAnalysisService;

    /** Read-only preview: never creates records. */
    @PostMapping("/importWechat")
    public AjaxResult importWechat(@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024) return AjaxResult.error("请选择不超过5MB的微信Excel账单");
        java.util.List<com.alibaba.fastjson2.JSONObject> rows = new java.util.ArrayList<>();
        PxBookkeepingRecord query = new PxBookkeepingRecord();
        query.setCreateBy(com.pnkx.common.utils.SecurityUtils.getUserId());
        List<PxBookkeepingRecord> existing = pxBookkeepingRecordService.selectPxBookkeepingRecordAll(query);
        try (org.apache.poi.ss.usermodel.Workbook book = org.apache.poi.ss.usermodel.WorkbookFactory.create(file.getInputStream())) {
            org.apache.poi.ss.usermodel.Sheet sheet = book.getSheetAt(0);
            org.apache.poi.ss.usermodel.DataFormatter fmt = new org.apache.poi.ss.usermodel.DataFormatter();
            java.util.Map<String, Integer> columns = new java.util.HashMap<>();
            for (org.apache.poi.ss.usermodel.Row row : sheet) {
                if (columns.isEmpty()) {
                    for (org.apache.poi.ss.usermodel.Cell cell : row) {
                        if ("交易时间".equals(fmt.formatCellValue(cell).trim())) {
                            for (org.apache.poi.ss.usermodel.Cell header : row) columns.put(fmt.formatCellValue(header).trim(), header.getColumnIndex());
                            break;
                        }
                    }
                    if (!columns.isEmpty() && !columns.keySet().containsAll(java.util.List.of("交易时间", "收/支", "金额(元)", "交易单号", "支付方式", "当前状态"))) return AjaxResult.error("微信账单缺少必要列");
                    continue;
                }
                java.util.function.Function<String, String> value = key -> columns.containsKey(key) ? fmt.formatCellValue(row.getCell(columns.get(key))).trim() : "";
                if (value.apply("交易时间").isEmpty()) continue;
                if (rows.size() >= 200) return AjaxResult.error("单次最多导入200条，请缩短账单时间范围");
                com.alibaba.fastjson2.JSONObject item = new com.alibaba.fastjson2.JSONObject();
                org.apache.poi.ss.usermodel.Cell date = row.getCell(columns.get("交易时间"));
                String time = date.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    ? org.apache.poi.ss.usermodel.DateUtil.getLocalDateTime(date.getNumericCellValue()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : value.apply("交易时间");
                try { java.time.LocalDateTime.parse(time, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")); }
                catch (RuntimeException e) { return AjaxResult.error("第" + (row.getRowNum()+1) + "行时间格式无效"); }
                java.math.BigDecimal money;
                try { money = new java.math.BigDecimal(value.apply("金额(元)").replace("¥", "").replace("￥", "").replace(",", "")).setScale(2, java.math.RoundingMode.UNNECESSARY); }
                catch (RuntimeException e) { return AjaxResult.error("第" + (row.getRowNum()+1) + "行金额无效"); }
                String direction = value.apply("收/支");
                String source = value.apply("交易类型") + " / " + value.apply("交易对方") + " / " + value.apply("商品") + " / " + value.apply("支付方式") + " / " + value.apply("当前状态");
                String order = value.apply("交易单号");
                // 与 AI 重复账单排查共用同一套判定：本人账单内同日同金额或同交易单号
                PxBookkeepingRecord candidate = new PxBookkeepingRecord();
                candidate.setCreateBy(com.pnkx.common.utils.SecurityUtils.getUserId());
                candidate.setPayTime(java.sql.Timestamp.valueOf(java.time.LocalDateTime.parse(time, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))));
                candidate.setMoney(money);
                candidate.setRemark(source + " 微信单号:" + order);
                boolean duplicate = pxBookkeepingRecordService.isDuplicateRecord(candidate, existing);
                boolean supported = ("收入".equals(direction) || "支出".equals(direction)) && money.signum() > 0;
                item.put("payTime", time); item.put("money", money.toPlainString());
                item.put("typeDifference", "收入".equals(direction) ? "0" : "1");
                item.put("remark", source + " 微信单号:" + order);
                item.put("sourceOrder", order); item.put("source", source); item.put("imported", true);
                item.put("selected", supported && !duplicate && !value.apply("当前状态").contains("退款") && !value.apply("当前状态").contains("关闭"));
                item.put("importStatus", duplicate ? "疑似重复（同日同金额或同单号）" : supported ? "待核对" : "中性交易，请手动确认类型");
                rows.add(item);
            }
            if (columns.isEmpty()) return AjaxResult.error("未找到微信账单明细表头");
        } catch (IllegalArgumentException e) {
            return AjaxResult.error("无法读取Excel文件");
        }
        return AjaxResult.success(rows);
    }

    /**
     * 获取AI分析结果
     * @return 描述
     */
    @RequestMapping("/aiAnalysis")
    public AjaxResult aiAnalysis(@RequestParam(value = "isAll", required = false, defaultValue = "false") Boolean isAll) {
        // 统一分析：analysisEnabled 且名单匹配时走精确统计；失败回原入口，协议不变
        if (agentAnalysisService.allowed(com.pnkx.common.utils.SecurityUtils.getUserId())) {
            try {
                return AjaxResult.success(agentAnalysisService.bookkeepingAnalysis(isAll));
            } catch (Exception e) {
                logger.warn("统一账单分析失败，回退原入口: {}", e.getMessage());
            }
        }
        return AjaxResult.success(pxBookkeepingRecordService.aiAnalysis(isAll));
    }

    /**
     * 写SSE数据（符合SSE标准：多行文本每行加 data: 前缀）
     */
    private void writeSse(OutputStream out, String data) throws IOException {
        String[] lines = data.split("\n", -1);
        for (String line : lines) {
            out.write(("data: " + line + "\n").getBytes(StandardCharsets.UTF_8));
        }
        out.write("\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /**
     * AI账单分析（流式输出）
     * 直接写入HttpServletResponse，避免SseEmitter触发async dispatch导致AccessDenied
     */
    @GetMapping(value = "/aiAnalysis/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void aiAnalysisStream(@RequestParam(value = "isAll", required = false, defaultValue = "false") Boolean isAll,
                                 HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        OutputStream out = response.getOutputStream();
        CountDownLatch latch = new CountDownLatch(1);

        java.util.function.Consumer<String> onChunk = chunk -> {
            try {
                writeSse(out, chunk);
                if ("[DONE]".equals(chunk)) {
                    latch.countDown();
                }
            } catch (IOException e) {
                logger.error("流式发送失败: {}", e.getMessage());
                latch.countDown();
            }
        };
        Runnable onError = () -> {
            try {
                writeSse(out, "分析数据时出错，请重试。");
            } catch (IOException e) {
                logger.error("错误消息发送失败: {}", e.getMessage());
            } finally {
                latch.countDown();
            }
        };
        if (agentAnalysisService.allowed(com.pnkx.common.utils.SecurityUtils.getUserId())) {
            agentAnalysisService.bookkeepingAnalysisStream(isAll, onChunk, onError);
        } else {
            pxBookkeepingRecordService.aiAnalysisStream(isAll, onChunk, onError);
        }

        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * AI解析自然语言为记账数据
     * @param text 用户输入的自然语言
     * @return 解析结果
     */
    @PostMapping("/aiParse")
    public AjaxResult aiParse(@RequestParam("text") String text) {
        return AjaxResult.success(pxBookkeepingRecordService.aiParse(text));
    }

    @PostMapping("/aiBatchParse")
    public AjaxResult aiBatchParse(@RequestParam("text") String text) {
        return AjaxResult.success(pxBookkeepingRecordService.aiBatchParse(text));
    }

    @GetMapping(value = "/aiParse/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void aiParseStream(@RequestParam("text") String text, HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        OutputStream out = response.getOutputStream();
        CountDownLatch latch = new CountDownLatch(1);

        pxBookkeepingRecordService.aiParseStream(text,
                chunk -> {
                    try {
                        writeSse(out, chunk);
                        if ("[DONE]".equals(chunk)) {
                            latch.countDown();
                        }
                    } catch (IOException e) {
                        logger.error("流式发送失败: {}", e.getMessage());
                        latch.countDown();
                    }
                },
                () -> {
                    try {
                        writeSse(out, "解析数据时出错，请重试。");
                    } catch (IOException e) {
                        logger.error("错误消息发送失败: {}", e.getMessage());
                    } finally {
                        latch.countDown();
                    }
                }
        );

        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 查询账本记录列表
     */
    @GetMapping("/list")
    public TableDataInfo list(PxBookkeepingRecord pxBookkeepingRecord) {
        startPage();
        return pxBookkeepingRecordService.selectPxBookkeepingRecordList(pxBookkeepingRecord);
    }

    /**
     * 导出账单（按查询条件，通常为当月）
     */
    @Log(title = "记账记录", businessType = BusinessType.EXPORT)
    @RequestMapping(value = "/export", method = {RequestMethod.GET, RequestMethod.POST})
    public AjaxResult export(PxBookkeepingRecord pxBookkeepingRecord) {
        List<PxBookkeepingRecord> list = pxBookkeepingRecordService.selectPxBookkeepingRecordAll(pxBookkeepingRecord);
        ExcelUtil<PxBookkeepingRecord> util = new ExcelUtil<PxBookkeepingRecord>(PxBookkeepingRecord.class);
        return util.exportExcel(list, "账单数据");
    }

    /**
     * 获取账本记录详细信息
     */
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id) {
        return AjaxResult.success(pxBookkeepingRecordService.selectPxBookkeepingRecordById(id));
    }

    /**
     * 新增账本记录
     */
    @Log(title = "新增账本记录", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxBookkeepingRecord pxBookkeepingRecord) {
        int rows = pxBookkeepingRecordService.insertPxBookkeepingRecord(pxBookkeepingRecord);
        if (rows > 0) {
            return AjaxResult.success(pxBookkeepingRecord.getId());
        }
        return AjaxResult.error();
    }

    /**
     * 批量新增账本记录
     */
    @Log(title = "批量新增账本记录", businessType = BusinessType.INSERT)
    @PostMapping("/batch")
    public AjaxResult addBatch(@RequestBody java.util.List<PxBookkeepingRecord> list) {
        return toAjax(pxBookkeepingRecordService.insertBatchRecord(list));
    }

    /**
     * 修改账本记录
     */
    @Log(title = "修改账本记录", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody PxBookkeepingRecord pxBookkeepingRecord) {
        return toAjax(pxBookkeepingRecordService.updatePxBookkeepingRecord(pxBookkeepingRecord));
    }

    /**
     * 删除账本记录
     */
    @Log(title = "账本记录", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(pxBookkeepingRecordService.deletePxBookkeepingRecordByIds(ids));
    }
}

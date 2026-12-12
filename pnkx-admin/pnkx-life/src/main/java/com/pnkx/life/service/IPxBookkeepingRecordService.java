package com.pnkx.life.service;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.impl.BookkeepingDuplicates;

import java.util.List;

/**
 * @author PHY
 * @classname IPxBookkeepingRecordService
 * @data 2021/11/18 0018 14:35
 * @description 描述
 */
public interface IPxBookkeepingRecordService {
    /**
     * 查询账本记录
     *
     * @param id 账本记录ID
     * @return 账本记录
     */
    public PxBookkeepingRecord selectPxBookkeepingRecordById(Long id);

    /**
     * 查询账本记录列表（分页，依赖 ThreadLocal 拦截器分页）
     *
     * @param pxBookkeepingRecord 账本记录
     * @return 分页数据
     */
    public TableDataInfo selectPxBookkeepingRecordList(PxBookkeepingRecord pxBookkeepingRecord);

    /**
     * 查询账本记录列表（不分页，供全局检索等场景使用）
     *
     * @param pxBookkeepingRecord 账本记录
     * @return 账本记录集合
     */
    public List<PxBookkeepingRecord> selectPxBookkeepingRecordAll(PxBookkeepingRecord pxBookkeepingRecord);

    /**
     * 查询本人一段时间内的账本记录（供 AI 修改账单时定位目标），按消费时间倒序
     * <p>
     * cond.createBy 必填；params.beginTime / params.endTime 为消费日 yyyy-MM-dd（可空，都不给时取最近 90 天）；
     * searchValue 匹配备注、分类、账户。
     *
     * @param cond 查询条件
     * @return 账本记录集合（最多 3000 条）
     */
    public List<PxBookkeepingRecord> selectOwnedPxBookkeepingRecords(PxBookkeepingRecord cond);

    /**
     * 查询疑似重复账单分组：同一创建人内「同日 + 同金额」或「备注含相同交易单号」
     * <p>
     * 查询条件同 {@link #selectOwnedPxBookkeepingRecords(PxBookkeepingRecord)}，只返回两条及以上的组，不会删除任何账单。
     *
     * @param cond 查询条件
     * @return 疑似重复分组
     */
    public List<BookkeepingDuplicates.Group> findDuplicateRecords(PxBookkeepingRecord cond);

    /**
     * 判断待导入账单是否与已有账单重复（同创建人内同日同金额或同单号）
     *
     * @param candidate 待导入账单（createBy/payTime/money/remark）
     * @param existing  已有账单
     * @return 是否疑似重复
     */
    public boolean isDuplicateRecord(PxBookkeepingRecord candidate, List<PxBookkeepingRecord> existing);

    /**
     * 新增账本记录
     *
     * @param pxBookkeepingRecord 账本记录
     * @return 结果
     */
    public int insertPxBookkeepingRecord(PxBookkeepingRecord pxBookkeepingRecord);

    /**
     * 批量新增账本记录
     *
     * @param list 账本记录列表
     * @return 结果
     */
    public int insertBatchRecord(List<PxBookkeepingRecord> list);

    /**
     * 修改账本记录
     *
     * @param pxBookkeepingRecord 账本记录
     * @return 结果
     */
    public int updatePxBookkeepingRecord(PxBookkeepingRecord pxBookkeepingRecord);

    /**
     * 批量删除账本记录
     *
     * @param ids 需要删除的账本记录ID
     * @return 结果
     */
    public int deletePxBookkeepingRecordByIds(Long[] ids);

    /**
     * 删除账本记录信息
     *
     * @param id 账本记录ID
     * @return 结果
     */
    public int deletePxBookkeepingRecordById(Long id);

    /**
     * AI分析记账
     * @return 结果
     */
    JSONObject aiAnalysis();

    /**
     * AI分析记账（带开关）
     * @param isAll 是否分析所有人的记录
     * @return 结果
     */
    JSONObject aiAnalysis(Boolean isAll);

    /**
     * AI账单分析（流式思考过程）
     * @param onChunk 每当有思考内容更新时回调
     * @param onError 发生错误时的回调
     */
    void aiAnalysisStream(java.util.function.Consumer<String> onChunk, Runnable onError);

    /**
     * AI账单分析（流式思考过程，带开关）
     * @param isAll 是否分析所有人的记录
     * @param onChunk 每当有思考内容更新时回调
     * @param onError 发生错误时的回调
     */
    void aiAnalysisStream(Boolean isAll, java.util.function.Consumer<String> onChunk, Runnable onError);

    /**
     * AI解析自然语言为记账数据
     * @param text 用户输入的自然语言
     * @return 解析后的记账数据JSON
     */
    JSONObject aiParse(String text);

    /**
     * AI批量解析自然语言为多条记账数据
     * @param text 用户输入的多行自然语言
     * @return 解析后的记账数据列表JSON
     */
    JSONObject aiBatchParse(String text);

    /**
     * AI解析自然语言（流式思考过程）
     * @param text 用户输入的自然语言
     * @param onChunk 每当有思考内容更新时回调
     */
    void aiParseStream(String text, java.util.function.Consumer<String> onChunk, Runnable onError);
}

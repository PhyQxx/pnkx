export function eligibleItems(items) {
    return items.filter((i) => i.fulfillmentState === 'purchased' && !i.batchId);
}
export function businessToday(now = new Date()) {
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Shanghai',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit'
    }).formatToParts(now);
    const get = (t) => parts.find((p) => p.type === t).value;
    return `${get('year')}-${get('month')}-${get('day')}`;
}
export function checkoutError(form, batchId, items, today = businessToday()) {
    const ids = form.purchasedItemIds || [];
    if (!batchId) {
        if (!ids.length || ids.length > 200) return '请选择 1 至 200 项本次采购的商品';
        const eligible = new Set(eligibleItems(items).map((i) => String(i.id)));
        if (ids.some((id) => !eligible.has(String(id)))) return '部分商品状态已变化，请重新打开结算并核对';
        // 买入并入库只针对本次结算的商品
        const purchased = new Set(ids.map(String));
        if ((form.stockIn || []).some((id) => !purchased.has(String(id))))
            return '入库的商品必须是本次结算的商品';
    }
    if (form.recordExpense || batchId) {
        const amount = String(form.totalAmount ?? '').trim();
        if (!/^\d+(\.\d{1,2})?$/.test(amount) || !Number.isFinite(Number(amount)))
            return '请输入实际总额，最多两位小数';
        if (!form.accountId) return '请选择扣费账户';
        if (!form.classificationId) return '请选择支出分类';
        const date = form.paidAt;
        if (
            !/^\d{4}-\d{2}-\d{2}$/.test(date || '') ||
            Number.isNaN(Date.parse(date)) ||
            new Date(date).toISOString().slice(0, 10) !== date
        )
            return '请选择有效的扣费日期';
        if (date > today) return '扣费日期不能晚于今天';
    }
    return '';
}
export function checkoutPayload(form, batchId) {
    const payload = { recordExpense: !!(form.recordExpense || batchId) };
    if (!batchId)
        payload.purchasedItemIds = [...(form.purchasedItemIds || [])].sort((a, b) =>
            String(a).localeCompare(String(b))
        );
    // 没勾「买入并入库」时不带该字段，老接口与请求指纹都不受影响
    if (!batchId && form.stockIn?.length)
        payload.stockIn = [...form.stockIn].sort((a, b) => String(a).localeCompare(String(b)));
    if (payload.recordExpense) {
        payload.totalAmount = String(form.totalAmount).trim();
        payload.accountId = form.accountId;
        payload.classificationId = form.classificationId;
        payload.paidAt = form.paidAt;
    }
    return payload;
}
// 结算成功后的提示：入库结果由后端返回（stockedIn 入库条数 / skipped 因单位不一致未入库的名称）
export function checkoutSuccessMessage(data, batchId) {
    if (batchId) return '本批次支出已记录';
    let text = '本次采购已结算，未选择的商品保持原状';
    if (data && typeof data.stockedIn === 'number') {
        text += `，已入库 ${data.stockedIn} 项到家庭库存`;
        if (Array.isArray(data.skipped) && data.skipped.length)
            text += `；${data.skipped.join('、')} 因单位与库存不一致未入库，请到家庭库存手动登记`;
    }
    return text;
}
// Keep the same key for identical retries, including switching away and back after a failure.
export function requestKeyCache(makeKey) {
    const keys = new Map();
    return (payload) => {
        const fingerprint = JSON.stringify(payload);
        if (!keys.has(fingerprint)) keys.set(fingerprint, makeKey());
        return keys.get(fingerprint);
    };
}

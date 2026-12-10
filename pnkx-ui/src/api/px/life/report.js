import request from '@/utils/request'

export function getLifeReportData(params) {
  return request({
    url: '/lifeReport/data',
    method: 'get',
    params
  })
}

export function getLifeReportHistory(limit = 20) {
  return request({
    url: '/lifeReport/history',
    method: 'get',
    params: { limit }
  })
}

// ---------- 新路径：报告运行 API（后端默认关闭，未开放时报错即回退旧 /stream） ----------

// 建立一次报告运行：{requestId, period, reportType, startDate?, endDate?, compareMode?}
export function createReportRun(data) {
  return request({
    url: '/lifeReport/runs',
    method: 'post',
    data
  })
}

// 本人运行状态
export function getReportRun(runId) {
  return request({
    url: `/lifeReport/runs/${runId}`,
    method: 'get'
  })
}

// 仅本人取消，幂等
export function cancelReportRun(runId) {
  return request({
    url: `/lifeReport/runs/${runId}/cancel`,
    method: 'post'
  })
}

// 报告详情（含范围口径、引用与限制说明）
export function getReportDetail(reportId) {
  return request({
    url: `/lifeReport/${reportId}`,
    method: 'get'
  })
}

// 报告追问
export function followUpReport(reportId, data) {
  return request({
    url: `/lifeReport/${reportId}/follow-ups`,
    method: 'post',
    data
  })
}

// ---------- 本人报告订阅（任务与邮件投递的显式开关） ----------

export function getReportSubscription() {
  return request({
    url: '/lifeReport/subscription',
    method: 'get'
  })
}

export function updateReportSubscription(data) {
  return request({
    url: '/lifeReport/subscription',
    method: 'put',
    data
  })
}

// 报告行动与复盘：事实快照列表
export function listLifeReportInsights() {
  return request({
    url: '/lifeReport/insights',
    method: 'get'
  })
}

// 生成当前周期事实快照
export function createInsightSnapshot(data) {
  return request({
    url: '/lifeReport/insights',
    method: 'post',
    data: data
  })
}

// 预览后续行动（返回操作计划）
export function previewInsightAction(id, data) {
  return request({
    url: '/lifeReport/insights/' + id + '/action-preview',
    method: 'post',
    data: data
  })
}

// 确认执行行动（创建待办）
export function acceptInsightAction(id, data) {
  return request({
    url: '/lifeReport/insights/' + id + '/accept',
    method: 'post',
    data: data
  })
}

// 忽略一条事实快照
export function dismissInsight(id) {
  return request({
    url: '/lifeReport/insights/' + id + '/dismiss',
    method: 'post'
  })
}

// 当前来源明细（可能与快照不同）
export function listInsightSources(id, pageNum) {
  return request({
    url: '/lifeReport/insights/' + id + '/sources',
    method: 'get',
    params: { pageNum }
  })
}

// 查询操作计划详情
export function getOperationPlan(id) {
  return request({
    url: '/operation-plans/' + id,
    method: 'get'
  })
}

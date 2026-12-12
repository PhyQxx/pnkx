import request from '@/utils/request'

/**
 * AI 运行观测（TD-02）：基于 px_ai_run / px_ai_run_span 的只读聚合
 */

// 按天概览：调用量、成功/失败/取消、Token 总量、P50/P95 耗时
export function getDailySummary(days) {
  return request({
    url: '/ai/observability/summary',
    method: 'get',
    params: { days }
  })
}

// 按 Profile 聚合：调用分布、平均耗时与 Token
export function getByProfile(days) {
  return request({
    url: '/ai/observability/by-profile',
    method: 'get',
    params: { days }
  })
}

// 近期失败/取消明细（分页）
export function listRecentErrors(query) {
  return request({
    url: '/ai/observability/recent-errors',
    method: 'get',
    params: query
  })
}

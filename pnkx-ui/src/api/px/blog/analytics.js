import request from '@/utils/request'
export const analyticsReport = params => request({ url: '/admin/analytics/report', method: 'get', silentError: true, params })
export const analyticsEvents = params => request({ url: '/admin/analytics/events', method: 'get', silentError: true, params })

export const analyticsFunnels = params => request({ url: '/admin/analytics/funnels', method: 'get', silentError: true, params })

export const analyticsRetention = () => request({ url: '/admin/analytics/retention', method: 'get', silentError: true })

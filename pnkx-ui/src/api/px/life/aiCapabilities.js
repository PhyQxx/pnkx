import request from '@/utils/request'

// 新 Agent 能力开关（ai.agent.capabilities）：与旧功能配置分参数保存，默认全部关闭
export function getAiCapabilities() {
  return request({
    url: '/aiConfig/capabilities',
    method: 'get'
  })
}

export function saveAiCapabilities(data) {
  return request({
    url: '/aiConfig/capabilities',
    method: 'put',
    data
  })
}

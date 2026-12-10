import request from '@/utils/request'

// A2 知识问答：SSE 流（data 行 JSON 协议），citations 打开前实时重验
export function askKnowledge(data) {
  const baseUrl = import.meta.env.VUE_APP_BASE_API
  const token = localStorage.getItem('Admin-Token') || localStorage.getItem('Token')
  return fetch(baseUrl + '/ai/knowledge/ask', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: token ? 'Bearer ' + token : ''
    },
    body: JSON.stringify(data)
  })
}

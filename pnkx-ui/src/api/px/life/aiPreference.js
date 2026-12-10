import request from '@/utils/request'

// 本人长期偏好（A6）：显式确认、revision 防覆盖、删除写墓碑并停止注入
export function getAiPreferences() {
  return request({
    url: '/ai/preferences',
    method: 'get'
  })
}

export function confirmAiPreference(data) {
  return request({
    url: '/ai/preferences',
    method: 'put',
    data
  })
}

export function deleteAiPreference(namespace, key) {
  return request({
    url: `/ai/preferences/${namespace}/${key}`,
    method: 'delete'
  })
}

export function setAiPreferenceInjection(enabled) {
  return request({
    url: `/ai/preferences/injection/${enabled}`,
    method: 'put'
  })
}

// 预览与确认："帮我记住"类请求只生成预览，确认后才保存
export function createAiPreferencePreview(data) {
  return request({
    url: '/ai/preferences/previews',
    method: 'post',
    data
  })
}

export function confirmAiPreferencePreview(previewId) {
  return request({
    url: `/ai/preferences/previews/${previewId}/confirm`,
    method: 'post'
  })
}

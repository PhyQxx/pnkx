import request from '@/utils/request'

// 模型结构化输出能力：管理员手动探测（合成数据），模型编辑后需重测
export function getAiModelCapability(modelConfigId) {
  return request({
    url: `/aiModel/capability/${modelConfigId}`,
    method: 'get'
  })
}

export function probeAiModelCapability(modelConfigId) {
  return request({
    url: `/aiModel/capability/${modelConfigId}/probe`,
    method: 'post'
  })
}

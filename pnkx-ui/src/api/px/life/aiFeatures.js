import request from '@/utils/request'
export function getAiFeatures() { return request({ url: '/aiConfig/features', method: 'get' }) }
export function saveAiFeatures(data) { return request({ url: '/aiConfig/features', method: 'put', data }) }

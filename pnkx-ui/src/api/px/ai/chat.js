import { currentTurnId, createTurnId } from '@/utils/chatHistoryPolicy'
import request from '@/utils/request'

/**
 * AI聊天对话
 * @param {string} question - 用户问题
 */
export function chat(question) {
  return request({
    url: '/ai/chat',
    method: 'post',
    params: { question }
  })
}

/**
 * 获取默认AI模型配置
 */
export function getDefaultModel() {
  return request({
    url: '/aiModel/getDefault',
    method: 'get'
  })
}

/**
 * 获取AI模型列表
 */
export function listModels() {
  return request({
    url: '/aiModel/list',
    method: 'get'
  })
}

/**
 * AI流式对话
 * @param {string} question - 用户问题
 * @param {boolean} thinking - 是否开启思考模式
 * @returns {Promise<Response>} fetch Response with ReadableStream
 */
export function chatStream(question, messages = [], modelId = null, thinking = null, sessionId = null, planId = null, requestId = null, signal = undefined) {
  const baseUrl = import.meta.env.VUE_APP_BASE_API
  const url = baseUrl + '/ai/chat/stream'
  const token = localStorage.getItem('Admin-Token') || localStorage.getItem('Token')
  const body = { question, messages, requestId: requestId || currentTurnId(sessionId) || createTurnId() }
  if (sessionId) body.sessionId = sessionId
  if (planId) body.planId = planId
  if (modelId) {
    body.modelId = modelId
  }
  if (thinking !== null) {
    body.thinking = thinking
  }
  return fetch(url, {
    method: 'POST',
    signal,
    headers: {
      'Content-Type': 'application/json',
      'Authorization': token ? 'Bearer ' + token : ''
    },
    body: JSON.stringify(body)
  })
}

function pendingActionStream(action, signal) {
  const baseUrl = import.meta.env.VUE_APP_BASE_API
  const token = localStorage.getItem('Admin-Token') || localStorage.getItem('Token')
  return fetch(baseUrl + '/ai/pending/' + action, {
    method: 'POST',
    signal,
    headers: {
      'Content-Type': 'application/json',
      'Authorization': token ? 'Bearer ' + token : ''
    }
  })
}

export function confirmPendingAction(signal) {
  return pendingActionStream('confirm', signal)
}

export function cancelPendingAction(signal) {
  return pendingActionStream('cancel', signal)
}

/**
 * AI 聊天历史：最近会话列表
 */
export function listChatSessions(beforeId) {
    return request({
        url: '/ai/chat/sessions',
        method: 'get',
        params: { beforeId }
    })
}

/**
 * AI 聊天历史：读取会话消息（升序）
 */
export function listChatMessages(sessionId, beforeId) {
    return request({
        url: '/ai/chat/messages',
        method: 'get',
        params: { sessionId, beforeId }
    })
}

/**
 * AI 聊天历史：追加一条本人消息
 */
export function appendChatMessage(data) {
    return request({
        url: '/ai/chat/messages',
        method: 'post',
        data
    })
}

/**
 * AI 聊天历史：清空本人会话
 */
export function clearChatSession(sessionId) {
    return request({
        url: '/ai/chat/sessions/' + sessionId,
        method: 'delete'
    })
}

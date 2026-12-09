import { ref, onBeforeUnmount, onDeactivated } from 'vue'
import { chatStream, confirmPendingAction, cancelPendingAction } from '@/api/px/ai/chat'
import { createChatStreamParser } from '@/utils/chatStreamParser'
import { isPendingDraftText, createTurnId } from '@/utils/chatHistoryPolicy'

// Each run captures its own message array and session. Late chunks cannot cross conversations.
export function useChatGeneration() {
  const isLoading = ref(false)
  const isThinking = ref(false)
  let controller
  function stop() { controller?.abort() }
  onBeforeUnmount(stop)
  onDeactivated(stop)

  async function run({ messages, sessionId, historyStore, text, modelId = null, thinking = null, action, onUpdate = () => {} }) {
    if (isLoading.value) return { status: 'busy' }
    controller = new AbortController()
    const signal = controller.signal
    isLoading.value = true
    isThinking.value = true
    const history = messages.filter(m => !m.status || m.status === 'complete').slice(-20)
      .map(({ role, content }) => ({ role, content }))
    const activePlanId = [...messages].reverse().find(m => m.planId)?.planId
    if (action) messages.forEach(m => { m.pendingAction = false })
    if (!action) {
      messages.push({ id: createTurnId(), role: 'user', content: text })
      historyStore?.recordUser(sessionId, text)
    }
    const assistant = { id: createTurnId(), role: 'assistant', content: '', progress: [], status: 'loading', action, retryText: action ? null : text }
    messages.push(assistant)
    // Vue proxies the inserted object; mutate the same reactive reference rendered by the view.
    const target = messages[messages.length - 1]
    let reader
    try {
      onUpdate()
      const response = action
        ? await (action === 'confirm' ? confirmPendingAction(signal) : cancelPendingAction(signal))
        : await chatStream(text, history, modelId, thinking, sessionId, activePlanId, null, signal)
      if (!response.ok || !response.body) throw new Error('请求失败')
      if (!(response.headers.get('content-type') || '').includes('text/event-stream')) throw new Error('响应格式错误')
      reader = response.body.getReader()
      const decoder = new TextDecoder()
      const parser = createChatStreamParser(chunk => {
        target.content += chunk
        isThinking.value = false
        target.pendingAction = isPendingDraftText(target.content)
      }, id => { target.planId = id }, event => {
        isThinking.value = false
        const existing = target.progress.find(item => item.id === event.id)
        const item = { id: event.id, title: event.title, status: event.status, thinkContent: '', isCanExpand: false }
        if (existing) Object.assign(existing, item)
        else target.progress.push(item)
      }, () => { throw new Error('服务暂时无法回复') })
      while (true) {
        const { done, value } = await reader.read()
        if (signal.aborted) throw new DOMException('Aborted', 'AbortError')
        if (done) break
        parser.push(decoder.decode(value, { stream: true }))
        onUpdate()
      }
      parser.push(decoder.decode())
      parser.finish()
      if (!target.content && !target.planId) throw new Error('回复为空')
      target.status = 'complete'
      historyStore?.recordAssistant(sessionId, target.content, target.planId)
      return { status: 'complete' }
    } catch (error) {
      target.status = signal.aborted ? 'stopped' : 'error'
      target.pendingAction = false
      return { status: target.status }
    } finally {
      target.progress.forEach(item => {
        if (item.status === 'loading') { item.status = 'error'; item.title += target.status === 'stopped' ? '（已停止）' : '（未完成）' }
      })
      if (reader) { try { await reader.cancel() } catch { /* disconnected */ } reader.releaseLock() }
      isLoading.value = false
      isThinking.value = false
      controller = null
      onUpdate()
    }
  }
  return { isLoading, isThinking, run, stop }
}

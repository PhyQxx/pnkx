<template>
  <BubbleList ref="list" class="chat-messages" :list="bubbles" max-height="100%" :auto-scroll="!loadingHistory" :show-back-button="true">
    <template #content="{ item }">
      <div :data-role="item.role">
      <Thinking v-if="item.status === 'loading' && !item.content && !item.progress?.some(p => p.status === 'loading')" content="正在等待回复…" />
      <ThoughtChain v-if="item.progress?.length" :thinking-items="item.progress" max-width="100%" />
      <div v-if="item.role === 'assistant'" class="message__content m-rich-content" v-html="format(item.content)"></div>
      <div v-else class="user-content message__content--user">{{ item.content }}</div>
      <span v-if="item.status === 'loading' && item.content" class="typing-cursor" aria-label="正在接收回复">▋</span>
      <slot name="plan" :item="item" />
      <p v-if="item.status === 'error'" class="message-state" role="status">{{ item.action ? '回复中断，请在操作计划核对执行结果。' : '回复失败，可重新发送。' }}</p>
      <p v-if="item.status === 'stopped'" class="message-state" role="status">{{ item.action ? '已停止接收回复，请在操作计划核对执行结果。' : '已停止生成' }}</p>
      <div v-if="item.role === 'assistant' && item.status !== 'loading'" class="message-actions">
        <button v-if="item.content" type="button" @click="copy(item.content)">复制</button>
        <button v-if="item.retryText && !item.planId" type="button" :disabled="loading" @click="$emit('retry', item.retryText)">重新发送</button>
      </div>
      </div>
    </template>
  </BubbleList>
</template>
<script setup>
import { ref, computed } from 'vue'
import { BubbleList, ThoughtChain, Thinking } from 'vue-element-plus-x'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { ElMessage } from 'element-plus'
const props = defineProps({ messages: { type: Array, default: () => [] }, loading: Boolean, loadingHistory: Boolean })
defineEmits(['retry'])
const list = ref(null)
const bubbles = computed(() => props.messages.map(m => ({ ...m, placement: m.role === 'user' ? 'end' : 'start' })))
function format(text) {
  const content = (text || '').replace(/\n?回复“确认”保存，回复“取消”放弃。/g, '').replace(/\[?\s*PENDING_CONFIRM\s*\]?/gi, '').trim()
  return DOMPurify.sanitize(String(marked.parse(content, { gfm: true, breaks: true })))
}
async function copy(text) {
  try { await navigator.clipboard.writeText(text); ElMessage.success('已复制') }
  catch { ElMessage.warning('复制失败，请手动选择文字复制') }
}
defineExpose({ scrollToBottom: () => list.value?.scrollToBottom(false), scrollToTop: () => list.value?.scrollToTop(false) })
</script>
<style scoped>
.chat-messages { flex: 1; min-height: 0; overflow: hidden; }
.user-content { white-space: pre-wrap; }
.message-state { color: var(--pnkx-text-secondary); font-size: 13px; }
.message-actions { display: flex; gap: 12px; margin-top: 8px; }
.message-actions button { background: transparent; border: 0; color: var(--pnkx-primary); cursor: pointer; padding: 4px 0; min-height: 32px; }
.message-actions button:disabled { opacity: .5; cursor: default; }
.chat-messages :deep(.elx-bubble__content) { border: 1px solid var(--pnkx-border); background: var(--pnkx-surface); color: var(--pnkx-text);  max-width: 100%; overflow-wrap: anywhere; }
.chat-messages :deep(.elx-bubble--end .elx-bubble__content) { background: var(--pnkx-primary-soft); }
.chat-messages :deep(pre) { max-width: 100%; overflow-x: auto; }
@media (max-width: 767px) { .message-actions button { min-height: 44px; } }
</style>

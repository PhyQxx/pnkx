<template>
  <!-- The fixed assistant sits above page content; its teleported poppers must sit above it. -->
  <ElConfigProvider :z-index="10000">
  <div class="ai-assistant" :class="{ 'is-external': externalTrigger }">
    <!-- 悬浮按钮 -->
    <transition name="ai-fab">
      <div v-if="!externalTrigger && !isOpen" class="ai-fab" @click="toggleOpen">
        <el-icon :size="28"><ChatDotRound /></el-icon>
      </div>
    </transition>

    <!-- 聊天面板 -->
    <transition name="ai-panel">
      <div v-if="isOpen" class="ai-panel" role="dialog" aria-label="AI 助手">
        <!-- 头部 -->
        <div class="ai-panel-header">
          <div class="header-left">
            <div class="avatar-icon">
              <el-icon :size="18"><Monitor /></el-icon>
            </div>
            <div class="header-info">
              <span class="header-title">AI 助手</span>
              <span class="header-status">{{ isLoading ? '正在处理你的请求' : '随时帮你处理生活小事' }}</span>
            </div>
          </div>
          <div class="header-actions">
            <AiToolCatalogButton />
            <el-tooltip content="新对话" placement="top">
              <button type="button" class="action-btn" aria-label="新建对话" :disabled="isLoading" @click="newConversation"><el-icon><Plus /></el-icon></button>
            </el-tooltip>
            <el-tooltip content="关闭" placement="top">
              <button type="button" class="action-btn" aria-label="关闭 AI 助手" @click="toggleOpen"><el-icon><Close /></el-icon></button>
            </el-tooltip>
          </div>
        </div>

        <!-- 消息区域 -->
        <div class="ai-panel-body" ref="bodyRef">
          <!-- 欢迎消息 -->
          <section v-if="messages.length === 0" class="assistant-welcome">
            <div class="welcome-mark"><el-icon :size="28"><ChatDotRound /></el-icon></div>
            <Welcome title="今天想处理什么？" description="记一笔开销、整理灵感，或聊聊你的生活。" variant="borderless" />
            <div class="welcome-suggestions">
              <p class="suggestions-label">试试这样开始</p>
              <Prompts :items="promptItems" wrap @item-click="handleQuickPrompt" />
            </div>
          </section>

          <!-- 消息列表 -->
          <template v-else>
            <ChatMessages :messages="messages" :loading="isLoading" @retry="sendText">
              <template #plan="{ item }"><ChatPlanCard v-if="item.planId" :plan-id="item.planId" :session-id="sessionId" :disabled="isLoading" /></template>
            </ChatMessages>

            <div v-if="showPendingActions" class="pending-actions">
              <el-button type="primary" size="small" :loading="isLoading" @click="handlePendingAction('confirm')">确认保存</el-button>
              <el-button size="small" :disabled="isLoading" @click="handlePendingAction('cancel')">取消</el-button>
            </div>

          </template>
        </div>

        <!-- 输入区域 -->
        <div class="ai-panel-footer">
          <ChatSender v-model="inputText" :loading="isLoading" @send="handleSend" @stop="generation.stop" />
        </div>
      </div>
    </transition>
  </div>
  </ElConfigProvider>
</template>

<script setup>
import { ElConfigProvider } from 'element-plus'
import AiToolCatalogButton from "@/components/AiToolCatalogButton.vue";
import ChatPlanCard from "@/components/ChatPlanCard.vue"
import ChatMessages from "@/components/ChatMessages.vue"
import ChatSender from "@/components/ChatSender.vue"
import { useChatGeneration } from "@/utils/chatGeneration"
import { useChatPrompts } from "@/utils/chatPrompts"
import { createChatHistoryStore, newSessionId } from "@/utils/chatHistoryPolicy"
import { ref, computed, nextTick, onMounted, onBeforeUnmount, getCurrentInstance } from 'vue'
import { ChatDotRound, Monitor, Close, Plus } from '@element-plus/icons-vue'
import { Welcome, Prompts } from 'vue-element-plus-x'
import { appendChatMessage, clearChatSession } from '@/api/px/ai/chat'

defineProps({
  externalTrigger: {
    type: Boolean,
    default: false
  }
})

const isOpen = ref(false)
const generation = useChatGeneration()
const { isLoading } = generation
const inputText = ref('')
const senderOptions = ref({ modelId: null, thinking: null })
const messages = ref([])
const bodyRef = ref(null)
// 悬浮助手每次打开页面开启新会话；消息保存到服务端供事后查阅，
// 不恢复旧会话，避免与聊天页当前会话交叉。
let sessionId = newSessionId()
const chatHistory = createChatHistoryStore({ appendMessage: appendChatMessage })
const { proxy } = getCurrentInstance()

// 外部页面（如礼物准备）通过全局事件唤起助手并自动发送问题
function handleExternalAsk(payload) {
  const question = typeof payload === 'string' ? payload : payload?.question
  ask(question)
}

const showPendingActions = computed(() => {
  const last = messages.value[messages.value.length - 1]
  return !!last && last.role === 'assistant' && last.pendingAction && !last.planId && !isLoading.value
})

const promptItems = useChatPrompts()

function toggleOpen() {
  isOpen.value = !isOpen.value
  if (isOpen.value) {
    nextTick(() => scrollToBottom())
  }
}

function newConversation() {
  if (isLoading.value) return
  const previous = sessionId
  sessionId = newSessionId()
  messages.value = []
  if (previous) {
    clearChatSession(previous).catch(() => {})
  }
}

function handleQuickPrompt(item) {
  if (isLoading.value) return
  inputText.value = item.label
  handleSend()
}
async function handlePendingAction(action) {
  const result = await generation.run({ messages: messages.value, sessionId, historyStore: chatHistory, action })
  if (result.status === 'complete') messages.value.forEach(m => { m.pendingAction = false })
}
async function handleSend(options) {
  if (options) senderOptions.value = options
  const text = inputText.value.trim()
  if (!text || isLoading.value) return
  inputText.value = ''
  await sendText(text)
}

// 供外部页面唤起：打开助手面板并自动发送指定问题
function ask(question) {
  const text = (question || '').trim()
  if (!text) return
  if (!isOpen.value) isOpen.value = true
  nextTick(() => {
    // 正在生成时不打断当前对话，避免并发流式写入
    if (isLoading.value) return
    sendText(text)
  })
}

async function sendText(text) {
  if (!text || isLoading.value) return
  if (inputText.value.trim() === text) inputText.value = ''
  const result = await generation.run({ messages: messages.value, sessionId, historyStore: chatHistory, text, ...senderOptions.value })
  if (['error', 'stopped'].includes(result.status) && !inputText.value) inputText.value = text
}

async function scrollToBottom() {
  await nextTick()
  if (bodyRef.value) {
    bodyRef.value.scrollTop = bodyRef.value.scrollHeight
  }
}

// ESC 关闭
function handleKeydown(e) {
  if (e.key === 'Escape' && isOpen.value) {
    isOpen.value = false
  }
}

onMounted(() => {
  document.addEventListener('keydown', handleKeydown)
  proxy?.$bus?.on('ai:ask', handleExternalAsk)
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', handleKeydown)
  proxy?.$bus?.off('ai:ask', handleExternalAsk)
})

defineExpose({
  toggleOpen,
  ask
})
</script>

<style lang="scss" scoped>
.ai-assistant {
  position: fixed;
  bottom: 24px;
  right: 24px;
  z-index: 9999;
  pointer-events: none;
  color: var(--pnkx-text);
  font-family: var(--el-font-family);

  &.is-external {
    top: calc(50% + 32px);
    bottom: auto;
    transform: translateY(-50%);
  }
}

.ai-fab {
  pointer-events: auto;
  width: 52px;
  height: 52px;
  border-radius: 18px;
  background: var(--pnkx-primary);
  color: var(--pnkx-text-inverse);
  display: grid;
  place-items: center;
  cursor: pointer;
  box-shadow: var(--pnkx-shadow-2);
  transition: transform .2s;
  &:hover { transform: translateY(-2px); }
}

.ai-panel {
  pointer-events: auto;
  width: min(460px, calc(100vw - 48px));
  height: min(660px, calc(100dvh - 112px));
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--pnkx-surface);
  border: 1px solid var(--pnkx-border);
  border-radius: 20px;
  box-shadow: 0 20px 64px rgb(22 43 78 / 16%), 0 4px 16px rgb(22 43 78 / 6%);
}

.ai-panel-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 18px;
  background: var(--pnkx-surface);
  border-bottom: 1px solid var(--pnkx-border-soft);
}
.header-left { display: flex; align-items: center; gap: 10px; min-width: 0; }
.avatar-icon {
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  display: grid;
  place-items: center;
  color: var(--pnkx-primary);
  background: var(--pnkx-primary-soft);
  border-radius: 12px;
}
.header-info { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.header-title { font-size: 15px; line-height: 20px; font-weight: 600; }
.header-status { font-size: 11px; line-height: 16px; color: var(--pnkx-text-secondary); white-space: nowrap; }
.header-actions { display: flex; align-items: center; gap: 6px; flex-shrink: 0; }
.action-btn {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  padding: 0;
  background: transparent;
  color: var(--pnkx-text-secondary);
  border: 0;
  border-radius: 8px;
  font-size: 18px;
  cursor: pointer;
  transition: color .2s, background .2s;
  &:hover { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
  &:disabled { opacity: .4; cursor: default; }
  &:focus-visible { outline: 2px solid var(--pnkx-primary); outline-offset: 2px; }
}

.ai-panel-body {
  flex: 1;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 16px;
  background: var(--pnkx-bg);

  :deep(.elx-bubble__content) {
    --elx-bubble-padding-y: 10px;
    --elx-bubble-padding-x: 12px;
    --elx-bubble-radius: 12px;
    font-size: 14px;
    line-height: 1.65;
  }
}

.assistant-welcome {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: clamp(12px, 4vh, 36px) 4px 16px;

  :deep(.elx-welcome) {
    --elx-welcome-filled-bg: transparent;
    --elx-welcome-title-color: var(--pnkx-text);
    --elx-welcome-description-color: var(--pnkx-text-secondary);
    padding: 0;
    text-align: center;
  }
  :deep(.elx-welcome__content) { min-width: 0; gap: 10px; }
  :deep(.elx-welcome__header) { justify-content: center; }
  :deep(.elx-welcome__title) { font-size: 22px; line-height: 1.4; letter-spacing: -.4px; }
  :deep(.elx-welcome__description) { font-size: 13px; line-height: 1.8; }
}
.welcome-mark {
  display: grid;
  place-items: center;
  width: 60px;
  height: 60px;
  margin: 0 auto 20px;
  color: var(--pnkx-primary);
  background: var(--pnkx-primary-soft);
  border: 1px solid var(--pnkx-border);
  border-radius: 20px;
}
.welcome-suggestions { margin-top: 30px; }
.suggestions-label { margin: 0 0 12px; font-size: 12px; color: var(--pnkx-text-muted); }
.welcome-suggestions {
  :deep(.elx-prompts__items) {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
    width: 100%;
    overflow: visible;
  }
  :deep(.elx-prompts__item) {
    box-sizing: border-box;
    width: 100%;
    min-width: 0;
    height: auto;
    min-height: 76px;
    margin: 0;
    padding: 14px;
    border: 1px solid var(--pnkx-border);
    border-radius: 12px;
    background: var(--pnkx-surface);
    transition: border-color .2s, background .2s;
    &:hover { border-color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
  }
  :deep(.elx-prompts__item-content-container), :deep(.elx-prompts__item-content) { min-width: 0; }
  :deep(.elx-prompts__item-label) {
    color: var(--pnkx-text);
    font-size: 13px;
    font-weight: 500;
    line-height: 1.65;
    white-space: normal;
    overflow-wrap: anywhere;
  }
}

.pending-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 12px; }
.ai-panel-footer {
  flex-shrink: 0;
  padding: 14px 16px 16px;
  background: var(--pnkx-surface);
  border-top: 1px solid var(--pnkx-border-soft);
  :deep(.sender-tools) { padding-top: 10px; gap: 8px; }
  :deep(.sender-tools > span) { flex-basis: 100%; text-align: right; }
  :deep(.sender-button) { min-height: 38px; }
}

.ai-fab-enter-active, .ai-fab-leave-active, .ai-panel-enter-active, .ai-panel-leave-active { transition: opacity .18s, transform .18s; }
.ai-fab-enter-from, .ai-fab-leave-to { opacity: 0; transform: scale(.92); }
.ai-panel-enter-from, .ai-panel-leave-to { opacity: 0; transform: translateY(8px); }

@media (max-width: 600px) {
  .ai-assistant, .ai-assistant.is-external {
    top: 88px;
    bottom: max(12px, env(safe-area-inset-bottom));
    left: 12px;
    right: 12px;
    transform: none;
  }
  .ai-panel { width: 100%; height: 100%; border-radius: 16px; }
  .ai-panel-header { padding: 12px; gap: 8px; }
  .header-status { font-size: 10px; }
  .avatar-icon { width: 32px; height: 32px; }
  .header-actions { gap: 2px; }
  .ai-panel-body { padding: 12px; }
  .ai-panel-footer { padding: 12px; }
  .assistant-welcome { padding-top: 16px; }
  .welcome-suggestions { margin-top: 22px; }
}
@media (prefers-reduced-motion: reduce) {
  .ai-fab, .ai-fab-enter-active, .ai-fab-leave-active, .ai-panel-enter-active, .ai-panel-leave-active { transition: none; }
}
</style>

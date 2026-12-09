<template>
    <div class="ai-chat" :style="{ '--chat-kb': keyboardInset + 'px' }">
        <!-- 顶部工具行：新建会话 / 操作计划入口（标题栏是共享的，入口放页面内） -->
        <div class="chat-toolbar">
            <button type="button" class="chat-toolbar__btn" :disabled="isLoading || voiceBusy" @click="newConversation">
                <van-icon name="plus" />
                <span>新建会话</span>
            </button>
            <feature-gate feature="operationPlanV2">
                <button
                    type="button"
                    class="chat-toolbar__btn"
                    :class="{ 'is-active': showOperationPlans }"
                    @click="showOperationPlans = !showOperationPlans"
                >
                    <van-icon name="notes-o" />
                    <span>操作计划与恢复</span>
                </button>
            </feature-gate>
        </div>

        <!-- 操作计划与恢复面板（operationPlanV2） -->
        <div v-if="showOperationPlans" class="chat-plans">
            <feature-gate feature="operationPlanV2">
                <div class="chat-plans__inner">
                    <operation-plans />
                </div>
            </feature-gate>
        </div>

        <!-- 消息区域 -->
        <div ref="bodyRef" class="chat-body">
            <!-- 欢迎消息 -->
            <div v-if="messages.length === 0" class="welcome">
                <div class="welcome__avatar">AI</div>
                <div class="welcome__title">你好，有什么可以帮你的？</div>
                <div class="welcome__subtitle">你可以直接跟我说：</div>
                <div class="welcome__prompts">
                    <button
                        v-for="prompt in quickPrompts"
                        :key="prompt.key"
                        type="button"
                        class="welcome__prompt"
                        @click="handleQuickPrompt(prompt.text)"
                    >
                        <span class="welcome__prompt-text">{{ prompt.text }}</span>
                    </button>
                </div>
            </div>

            <!-- 消息列表 -->
            <ChatMessages v-if="messages.length" :messages="messages" :loading="isLoading" @retry="sendText">
                <template #plan="{ item }"><chat-plan-card v-if="item.planId" :plan-id="item.planId" :session-id="sessionId" :disabled="isLoading" /></template>
            </ChatMessages>

            <!-- 回复确认保存/取消 -->
            <div v-if="showPendingActions" class="pending-actions">
                <button type="button" class="pending-btn pending-btn--confirm" :disabled="isLoading" @click="handlePendingAction('confirm')">
                    确认保存
                </button>
                <button type="button" class="pending-btn" :disabled="isLoading" @click="handlePendingAction('cancel')">取消</button>
            </div>

            <!-- 思考中 -->
        </div>

        <!-- 输入区域（固定在页面底部） -->
        <div class="chat-footer">
            <voice-input :disabled="isLoading" @busy="voiceBusy = $event" @result="appendVoiceText" />
            <div class="chat-footer__wrapper">
                <ChatSender v-model="inputText" mobile :loading="isLoading" :disabled="voiceBusy" @send="handleSend" @stop="generation.stop" />
            </div>
        </div>
    </div>
</template>

<script>
import ChatMessages from '@/components/ChatMessages.vue'
import ChatSender from '@/components/ChatSender.vue'
import { useChatGeneration } from '@/utils/chatGeneration'
import { useChatPrompts } from '@/utils/chatPrompts'
import { createChatHistoryStore, newSessionId, toLocalMessage } from '@/utils/chatHistoryPolicy'
import {
    listChatSessions,
    listChatMessages,
    appendChatMessage,
    clearChatSession
} from '@/api/px/ai/chat'
import VoiceInput from './components/VoiceInput.vue'
import ChatPlanCard from './components/ChatPlanCard.vue'
import OperationPlans from './components/OperationPlans.vue'

export default {
    name: 'MAiChat',
    components: { ChatPlanCard, OperationPlans, VoiceInput, ChatSender, ChatMessages },
    setup() { const generation = useChatGeneration(); return { generation, quickPrompts: useChatPrompts(), isLoading: generation.isLoading, isThinking: generation.isThinking } },
    data() {
        return {
            voiceBusy: false,
            showOperationPlans: false,
            sessionId: newSessionId(),
            inputText: '',
            senderOptions: { modelId: null, thinking: null },
            messages: [],
            messageId: 0,
            keyboardInset: 0

        }
    },
    computed: {
        showPendingActions() {
            const last = this.messages[this.messages.length - 1]
            return !!last && last.role === 'assistant' && last.pendingAction && !last.planId && !this.isLoading
        }
    },
    mounted() {
        this.history = createChatHistoryStore({
            appendMessage: appendChatMessage,
            loadMessages: (sessionId) => listChatMessages(sessionId)
        })
        this.restoreLatestSession()
        // 软键盘弹起自适应：visualViewport 被压缩的量作为高度扣减
        if (window.visualViewport) {
            window.visualViewport.addEventListener('resize', this.handleViewportChange)
            window.visualViewport.addEventListener('scroll', this.handleViewportChange)
            this.handleViewportChange()
        }
    },
    beforeUnmount() {
        if (window.visualViewport) {
            window.visualViewport.removeEventListener('resize', this.handleViewportChange)
            window.visualViewport.removeEventListener('scroll', this.handleViewportChange)
        }
    },
    methods: {
        appendVoiceText(text) {
            this.inputText = this.inputText ? `${this.inputText} ${text}` : text
        },
        handleViewportChange() {
            const vv = window.visualViewport
            if (!vv) return
            const inset = Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop))
            this.keyboardInset = inset
            if (inset > 0) this.scrollToBottom()
        },

        /**
         * 恢复服务端最近一次会话；恢复失败保留空的新会话
         */
        async restoreLatestSession() {
            try {
                const res = await listChatSessions()
                const sessions = res.data || []
                if (!sessions.length || this.isLoading || this.messages.length) return
                const id = sessions[0].sessionId
                const msgRes = await listChatMessages(id)
                if (this.isLoading || this.messages.length) return
                this.sessionId = id
                this.messages = (msgRes.data || []).map(toLocalMessage)
                this.messageId = this.messages.reduce((max, m) => Math.max(max, m.id), 0)
                await this.scrollToBottom()
            } catch (e) {
                console.warn('聊天历史恢复失败', e)
            }
        },

        newConversation() {
            if (this.isLoading || this.voiceBusy) return
            const previous = this.sessionId
            this.sessionId = newSessionId()
            this.messages = []
            this.messageId = 0
            if (previous) {
                clearChatSession(previous).catch(() => {})
            }
        },

        handleQuickPrompt(text) {
            if (this.isLoading || this.voiceBusy) return
            this.inputText = text
            this.handleSend()
        },

        async handleSend(options) {
            if (options) this.senderOptions = options
            const text = this.inputText.trim()
            if (!text || this.isLoading || this.voiceBusy) return

            this.inputText = ''
            await this.sendText(text)
        },

        async handlePendingAction(action) {
            if (this.voiceBusy) return
            const result = await this.generation.run({ messages: this.messages, sessionId: this.sessionId, historyStore: this.history, action })
            if (result.status === 'complete') this.messages.forEach(m => { m.pendingAction = false })
        },
        async sendText(text) {
            if (!text || this.isLoading || this.voiceBusy) return
            if (this.inputText.trim() === text) this.inputText = ''
            const result = await this.generation.run({ messages: this.messages, sessionId: this.sessionId, historyStore: this.history, text, ...this.senderOptions })
            if (['error', 'stopped'].includes(result.status) && !this.inputText) this.inputText = text
        },

        async scrollToBottom() {
            await this.$nextTick()
            const el = this.$refs.bodyRef
            if (el) el.scrollTop = el.scrollHeight
        }
    }
}
</script>

<style lang="scss" scoped>
.ai-chat {
    // 铺满导航栏以下区域；软键盘弹起时通过 --chat-kb 再扣减（visualViewport 自适应）
    height: calc(100vh - var(--van-nav-bar-height, 46px) - env(safe-area-inset-top, 0px) - var(--chat-kb, 0px));
    height: calc(100dvh - var(--van-nav-bar-height, 46px) - env(safe-area-inset-top, 0px) - var(--chat-kb, 0px));
    display: flex;
    flex-direction: column;
    overflow: hidden;
    background: var(--pnkx-bg);
}

// ============ 顶部工具行 ============
.chat-toolbar {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 6px 12px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border-soft);
}

.chat-toolbar__btn {
    display: flex;
    align-items: center;
    gap: 4px;
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 999px;
    padding: 4px 12px;

    &.is-active {
        color: var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
        border-color: var(--pnkx-primary);
    }

    &:disabled {
        opacity: 0.5;
    }

    &:active {
        opacity: 0.8;
    }
}

// ============ 操作计划面板 ============
.chat-plans {
    flex-shrink: 0;
    max-height: 55%;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
}

.chat-plans__inner {
    padding: 12px 12px 0;
}

// ============ 消息区域 ============
.chat-body {
    flex: 1;
    min-height: 0;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    padding: 10px 12px 0;
    -webkit-overflow-scrolling: touch;
}

// 欢迎区域
.welcome {
    display: flex;
    flex-direction: column;
    align-items: center;
    padding: 40px 20px;
}

.welcome__avatar {
    width: 50px;
    height: 50px;
    border-radius: 50%;
    background: var(--pnkx-primary);
    color: var(--pnkx-text-inverse);
    font-size: 18px;
    font-weight: bold;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-bottom: 12px;
}

.welcome__title {
    font-size: 17px;
    color: var(--pnkx-text);
    font-weight: 600;
    margin-bottom: 6px;
}

.welcome__subtitle {
    font-size: 13px;
    color: var(--pnkx-text-muted);
    margin-bottom: 16px;
}

.welcome__prompts {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    justify-content: center;
}

.welcome__prompt {
    display: flex;
    align-items: center;
    gap: 4px;
    padding: 8px 12px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: 999px;

    &:active {
        border-color: var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
    }
}

.welcome__prompt-icon {
    font-size: 14px;
}

.welcome__prompt-text {
    font-size: 13px;
    color: var(--pnkx-text-secondary);
}

// 回复确认按钮
.pending-actions {
    display: flex;
    gap: 8px;
    margin: -4px 0 14px 50px;
}

.pending-btn {
    min-height: 44px;
    line-height: 42px;
    padding: 0 16px;
    border-radius: 10px;
    font-size: 13px;
    border: 1px solid var(--pnkx-border);
    background: var(--pnkx-surface);
    color: var(--pnkx-text-secondary);

    &--confirm {
        background: var(--pnkx-primary);
        border-color: var(--pnkx-primary);
        color: var(--pnkx-text-inverse);
    }

    &:active {
        opacity: 0.82;
    }
}

// ============ 输入区域（页面底部） ============
.chat-footer {
    flex-shrink: 0;
    background: var(--pnkx-surface);
    border-top: 1px solid var(--pnkx-border-soft);
    padding-bottom: env(safe-area-inset-bottom);
}

.chat-footer__wrapper {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 12px;
}

</style>

<template>
    <div class="ai-chat-container">
        <div v-if="showSidebar" class="chat-sidebar">
            <div class="sidebar-header">
                <el-popover placement="right" :width="'min(600px, 90vw)'" trigger="click"
                    ><template #reference
                        ><el-button class="sidebar-action-btn">操作计划与恢复</el-button></template
                    ><feature-gate feature="operationPlanV2"><operation-plans /></feature-gate
                ></el-popover>
                <el-button type="primary" class="sidebar-action-btn" @click="newConversation">
                    <el-icon><Plus /></el-icon>
                    新建对话
                </el-button>
            </div>
            <Conversations :active="conversations[currentConvIndex]?.sessionId" :items="conversationItems" row-key="sessionId" label-key="title" groupable :load-more="loadMoreSessions" :load-more-loading="sessionsLoading"
                :show-built-in-menu="true" show-built-in-menu-type="always" :menu="conversationMenu"
                @change="item => switchConversation(conversations.findIndex(c => c.sessionId === item.sessionId))"
                @menu-command="(command, item) => deleteConversation(conversations.findIndex(c => c.sessionId === item.sessionId))" />
        </div>

        <div class="chat-main">
            <div class="chat-header">
                <el-button text aria-label="对话列表" :aria-expanded="showSidebar" @click="showSidebar = !showSidebar">
                    <el-icon><Operation /></el-icon>
                </el-button>
                <AiToolCatalogButton />
            </div>

            <div ref="chatBodyRef" class="chat-body">
                <el-button v-if="currentConversation?.hasMore" text :disabled="isLoading" @click="loadOlderMessages">加载更早消息</el-button>
                <el-alert v-if="historyError" title="历史消息加载失败" type="error" :closable="false"><el-button text @click="switchConversation(currentConvIndex)">重新加载</el-button></el-alert>
                <Prompts v-if="currentMessages.length === 0" :items="promptSuggestions" wrap @item-click="handlePromptSelect" />
                <template v-else>
                    <ChatMessages ref="messageListRef" :messages="currentMessages" :loading="isLoading" :loading-history="historyLoading" @retry="sendText">
                        <template #plan="{ item }"><ChatPlanCard v-if="item.planId" :plan-id="item.planId" :session-id="conversations[currentConvIndex]?.sessionId" :disabled="isLoading" /></template>
                    </ChatMessages>
                    <div v-if="showPendingActions" class="pending-actions">
                        <el-button type="primary" :loading="isLoading" @click="handlePendingAction('confirm')"
                            >确认保存</el-button
                        >
                        <el-button :disabled="isLoading" @click="handlePendingAction('cancel')">取消</el-button>
                    </div>
                </template>
            </div>

            <div class="chat-footer">
                <ChatSender v-model="inputText" :loading="generating" :disabled="historyLoading || !!historyError" @send="handleSend" @stop="generation.stop" />
            </div>
        </div>
    </div>
</template>

<script setup>
import AiToolCatalogButton from "@/components/AiToolCatalogButton.vue";
import ChatPlanCard from '@/components/ChatPlanCard.vue';
import ChatMessages from '@/components/ChatMessages.vue';
import ChatSender from '@/components/ChatSender.vue';
import { useChatGeneration } from '@/utils/chatGeneration';
import { useChatPrompts } from '@/utils/chatPrompts';
import { createChatHistoryStore, newSessionId, toLocalMessage } from '@/utils/chatHistoryPolicy';
import OperationPlans from '@/components/OperationPlans.vue';
import { ref, computed, nextTick, onMounted } from 'vue';
import { Plus, Operation } from '@element-plus/icons-vue';
import dayjs from 'dayjs';
import { Conversations, Prompts } from 'vue-element-plus-x';
import {
    listChatSessions,
    listChatMessages,
    appendChatMessage,
    clearChatSession
} from '@/api/px/ai/chat';

const inputText = ref('');
const generation = useChatGeneration();
const { isLoading: generating } = generation;
const historyLoading = ref(false);
const historyError = ref(false);
const sessionsLoading = ref(false);
const hasMoreSessions = ref(false);
const sessionCursor = ref(null);
const isLoading = computed(() => generating.value || historyLoading.value);
const messageListRef = ref(null);
const showSidebar = ref(typeof window !== 'undefined' ? window.innerWidth >= 992 : true);
const chatBodyRef = ref(null);
const senderOptions = ref({ modelId: null, thinking: null });

const conversations = ref([{ id: Date.now(), sessionId: newSessionId(), title: '新对话', messages: [], loaded: true }]);
const currentConvIndex = ref(0);

const chatHistory = createChatHistoryStore({
    appendMessage: appendChatMessage,
    loadMessages: (sessionId) => listChatMessages(sessionId)
});

const promptSuggestions = useChatPrompts();
const conversationItems = computed(() => conversations.value.map(c => ({ ...c, disabled: isLoading.value,
    group: !c.lastTime ? '本次新建' : dayjs(c.lastTime).isSame(dayjs(), 'day') ? '今天' : dayjs(c.lastTime).format('YYYY-MM-DD') })));
const currentConversation = computed(() => conversations.value[currentConvIndex.value]);
const conversationMenu = computed(() => [{ key: 'delete', label: '删除会话', command: 'delete', disabled: isLoading.value }]);

const currentMessages = computed(() => {
    return conversations.value[currentConvIndex.value]?.messages || [];
});

const showPendingActions = computed(() => {
    const last = currentMessages.value[currentMessages.value.length - 1];
    return !!last && last.role === 'assistant' && last.pendingAction && !last.planId && !isLoading.value;
});

onMounted(restoreSessions);

// 恢复服务端最近会话；没有历史时保留本地新对话
async function restoreSessions() {
    try {
        const res = await listChatSessions();
        const sessions = res.data || [];
        if (!sessions.length || isLoading.value || currentMessages.value.length) return;
        hasMoreSessions.value = sessions.length === 30;
        sessionCursor.value = sessions.at(-1)?.lastId;
        conversations.value = sessions.map((s) => ({
            ...s,
            id: s.lastId || Date.now() + Math.random(),
            sessionId: s.sessionId,
            title: s.title || '新对话',
            messages: [],
            loaded: false
        }));
        currentConvIndex.value = 0;
        await switchConversation(0);
    } catch (e) {
        console.warn('聊天会话恢复失败', e);
    }
}

async function handleSend(options) {
    if (options) senderOptions.value = options;
    const text = inputText.value.trim();
    if (!text || isLoading.value || historyError.value) return;

    inputText.value = '';
    await sendText(text);
}

async function handlePendingAction(action) {
    if (isLoading.value) return;
    const conv = conversations.value[currentConvIndex.value];
    const result = await generation.run({ messages: conv.messages, sessionId: conv.sessionId, historyStore: chatHistory, action });
    if (result.status === 'complete') conv.messages.forEach(m => { m.pendingAction = false; });
}

async function sendText(text) {
    if (!text || isLoading.value || historyError.value) return;
    if (inputText.value.trim() === text) inputText.value = '';
    const conv = conversations.value[currentConvIndex.value];
    if (!conv.messages.length) conv.title = text.slice(0, 20);
    const result = await generation.run({ messages: conv.messages, sessionId: conv.sessionId, historyStore: chatHistory,
        text, ...senderOptions.value });
    if (['error', 'stopped'].includes(result.status) && !inputText.value) inputText.value = text;
}

async function scrollToBottom() {
    await nextTick();
    if (chatBodyRef.value) {
        chatBodyRef.value.scrollTop = chatBodyRef.value.scrollHeight;
    }
}

function handlePromptSelect(item) {
    if (isLoading.value) return;
    inputText.value = item.label;
    handleSend();
}

function newConversation() {
    if (isLoading.value) return;
    conversations.value.push({
        id: Date.now(),
        sessionId: newSessionId(),
        title: '新对话',
        messages: [],
        loaded: true
    });
    currentConvIndex.value = conversations.value.length - 1;
    historyError.value = false;
}

async function switchConversation(index) {
    if (isLoading.value || index < 0) return;
    currentConvIndex.value = index;
    const conv = conversations.value[index];
    historyError.value = false;
    if (conv && !conv.loaded) {
        historyLoading.value = true;
        try {
            const res = await listChatMessages(conv.sessionId);
            conv.messages = (res.data || []).map(toLocalMessage);
            conv.hasMore = conv.messages.length === 50;
            conv.loaded = true;
        } catch {
            historyError.value = true;
        } finally { historyLoading.value = false; }
        await scrollToBottom();
    }
}

async function loadMoreSessions() {
    if (!hasMoreSessions.value || sessionsLoading.value || isLoading.value) return;
    sessionsLoading.value = true;
    try {
        const res = await listChatSessions(sessionCursor.value);
        const rows = res.data || [];
        hasMoreSessions.value = rows.length === 30;
        sessionCursor.value = rows.at(-1)?.lastId;
        const known = new Set(conversations.value.map(c => c.sessionId));
        conversations.value.push(...rows.filter(c => !known.has(c.sessionId)).map(c => ({ ...c, id: c.lastId, messages: [], loaded: false })));
    } catch { /* request utility reports the failure; preserve the cursor for retry */ }
    finally { sessionsLoading.value = false; }
}

async function loadOlderMessages() {
    if (isLoading.value) return;
    const conv = currentConversation.value;
    const beforeId = conv.messages.find(m => typeof m.id === 'number')?.id;
    if (!beforeId) return;
    historyLoading.value = true;
    try {
        const res = await listChatMessages(conv.sessionId, beforeId);
        const rows = res.data || [];
        const known = new Set(conv.messages.map(m => m.id));
        conv.messages.unshift(...rows.filter(m => !known.has(m.id)).map(toLocalMessage));
        conv.hasMore = rows.length === 50;
        await nextTick();
        await new Promise(requestAnimationFrame);
        messageListRef.value?.scrollToTop();
    } catch { /* keep earlier messages available for retry */ }
    finally { historyLoading.value = false; }
}

async function deleteConversation(index) {
    if (isLoading.value) return;
    const conv = conversations.value[index];
    try { if (conv?.sessionId) await clearChatSession(conv.sessionId); }
    catch { return; }
    const active = conversations.value[currentConvIndex.value];
    const removeIndex = conversations.value.findIndex(c => c.sessionId === conv.sessionId);
    if (removeIndex < 0) return;
    conversations.value.splice(removeIndex, 1);
    if (!conversations.value.length) {
        conversations.value.push({ id: Date.now(), sessionId: newSessionId(), title: '新对话', messages: [], loaded: true });
    }
    await switchConversation(Math.max(0, conversations.value.indexOf(active)));
}
</script>

<style lang="scss" scoped>
.ai-chat-container {
    display: flex;
    height: calc(100vh - 84px);
    background: var(--el-bg-color);
    border-radius: 8px;
    overflow: hidden;
}

.chat-sidebar {
    width: 260px;
    min-height: 0;
    flex-shrink: 0;
    background: var(--el-fill-color-light);
    border-right: 1px solid var(--el-border-color-lighter);
    display: flex;
    flex-direction: column;

    .sidebar-header {
        padding: 16px;
        display: flex;
        flex-direction: column;
        gap: 8px;

        :deep(.sidebar-action-btn) {
            width: 100%;
            margin-left: 0;
        }

        :deep(.el-button + .el-button) {
            margin-left: 0;
        }
    }

    :deep(.elx-conversations) { flex: 1; min-height: 0; }


}

.chat-main {
    flex: 1;
    display: flex;
    flex-direction: column;
    min-width: 0;
}

.chat-header {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 12px 16px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);
}

.chat-body {
    flex: 1;
    min-height: 0;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    padding: 20px;
    background: var(--pnkx-bg);

    :deep(.elx-bubble__content) {
        background: var(--pnkx-surface) !important;
        border: 1px solid var(--pnkx-border);
        color: var(--pnkx-text) !important;
    }

    :deep(.elx-bubble--end .elx-bubble__content) {
        background: var(--pnkx-primary-soft) !important;
        border-color: var(--pnkx-primary);
    }

    :deep(pre),
    :deep(pre code) {
        background: var(--pnkx-surface-muted) !important;
        color: var(--pnkx-text) !important;
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-md);
    }

    :deep(code) {
        color: var(--pnkx-primary);
        font-family: var(--font-family-mono);
    }

    :deep(.elx-prompts) {
        max-width: 100%;

        .elx-prompts__title {
            color: var(--pnkx-text-secondary);
        }

        .elx-prompts__items {
            gap: 10px;
            margin: 0;
            padding: 0;
        }

        .elx-prompts__item {
            margin: 0;
            max-width: 100%;
            box-sizing: border-box;
            background: var(--pnkx-surface-muted);
            border: 1px solid var(--pnkx-border);
            color: var(--pnkx-text);
            border-radius: var(--pnkx-radius-md);
            padding: 10px 16px;
            transition: border-color 0.2s, background-color 0.2s, color 0.2s, box-shadow 0.2s;
            cursor: pointer;

            &:hover,
            &.elx-prompts__item--hovered {
                border-color: var(--pnkx-primary);
                background: var(--pnkx-primary-soft);
                box-shadow: var(--pnkx-shadow-1);

                .elx-prompts__item-content .elx-prompts__item-label {
                    color: var(--pnkx-primary);
                }
            }

            &.elx-prompts__item--actived {
                border-color: var(--pnkx-primary);
                background: var(--pnkx-primary-soft);
            }

            &.elx-prompts__item--disabled {
                background: var(--pnkx-bg-soft);
                opacity: 0.6;
            }

            .elx-prompts__item-content {
                .elx-prompts__item-label {
                    color: var(--pnkx-text);
                    font-size: 14px;
                    font-weight: 500;
                }

                .elx-prompts__item-description {
                    color: var(--pnkx-text-secondary);
                }
            }
        }
    }
}

.pending-actions {
    display: flex;
    gap: 10px;
    margin: 12px 0 0 48px;
}

.chat-footer {
    padding: 14px 20px;
    background: var(--pnkx-surface);
    border-top: 1px solid var(--pnkx-border);
}

@media (max-width: 991.98px) {
    .chat-body {
        padding: 14px;
    }

    .chat-footer {
        padding: 12px 14px;
    }
}
</style>

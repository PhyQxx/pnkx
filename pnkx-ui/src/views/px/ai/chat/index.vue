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
            <div class="conversation-list">
                <div
                    v-for="(conv, index) in conversations"
                    :key="conv.id"
                    class="conversation-item"
                    :class="{ active: currentConvIndex === index }"
                    @click="switchConversation(index)"
                >
                    <el-icon class="conv-icon"><ChatDotRound /></el-icon>
                    <span class="conv-title">{{ conv.title }}</span>
                    <el-icon class="conv-delete" @click.stop="deleteConversation(index)"><Close /></el-icon>
                </div>
            </div>
        </div>

        <div class="chat-main">
            <div class="chat-header">
                <el-button text @click="showSidebar = !showSidebar">
                    <el-icon><Operation /></el-icon>
                </el-button>
                <span class="header-title">AI 助手</span>
                <AiToolCatalogButton />
                <el-select
                    v-model="selectedModel"
                    placeholder="选择模型"
                    size="small"
                    style="width: 180px; margin-left: auto"
                >
                    <el-option v-for="model in models" :key="model.id" :label="model.modelName" :value="model.id" />
                </el-select>
            </div>

            <div ref="chatBodyRef" class="chat-body">
                <template v-if="currentMessages.length === 0">
                    <Welcome
                        title="你好，我是 AI 助手"
                        description="基于 AgentScope 驱动，我可以帮你分析记账、管理生活、回答问题等。"
                    >
                        <template #extra>
                            <Prompts :items="promptSuggestions" wrap @item-click="handlePromptSelect" />
                        </template>
                    </Welcome>
                </template>
                <template v-else>
                    <BubbleList :list="bubbleList" :max-height="'calc(100vh - 220px)'">
                        <template #content="{ item }">
                            <XMarkDown :content="item.content" />
                            <ChatPlanCard v-if="item.planId" :plan-id="item.planId" :disabled="isLoading" />
                        </template>
                    </BubbleList>
                    <div v-if="showPendingActions" class="pending-actions">
                        <el-button type="primary" :loading="isLoading" @click="handlePendingAction('confirm')"
                            >确认保存</el-button
                        >
                        <el-button :disabled="isLoading" @click="handlePendingAction('cancel')">取消</el-button>
                    </div>
                    <Thinking v-if="isThinking" content="正在思考中..." />
                </template>
            </div>

            <div class="chat-footer">
                <div class="footer-toolbar">
                    <el-tooltip
                        content="开启后 AI 会先深度思考再回答，质量更高但更慢；关闭则直接快速回答"
                        placement="top"
                    >
                        <el-switch
                            v-model="thinkingEnabled"
                            inline-prompt
                            active-text="深度思考"
                            inactive-text="快速回答"
                            size="small"
                        />
                    </el-tooltip>
                </div>
                <div class="sender-wrapper">
                    <el-input
                        v-model="inputText"
                        type="textarea"
                        :rows="3"
                        placeholder="输入消息，按 Enter 发送..."
                        resize="none"
                        @keydown.enter.prevent="handleSend"
                    />
                    <div class="sender-actions">
                        <el-button type="primary" :loading="isLoading" @click="handleSend"> 发送 </el-button>
                    </div>
                </div>
            </div>
        </div>
    </div>
</template>

<script setup>
import AiToolCatalogButton from "@/components/AiToolCatalogButton.vue";
import ChatPlanCard from '@/components/ChatPlanCard.vue';
import { createChatStreamParser } from '@/utils/chatStreamParser';
import { createChatHistoryStore, newSessionId, toLocalMessage } from '@/utils/chatHistoryPolicy';
import OperationPlans from '@/components/OperationPlans.vue';
import { ref, computed, nextTick, onMounted } from 'vue';
import { Plus, ChatDotRound, Close, Operation } from '@element-plus/icons-vue';
import { BubbleList, Welcome, Prompts, Thinking } from 'vue-element-plus-x';
import {
    cancelPendingAction,
    chatStream,
    confirmPendingAction,
    listModels,
    listChatSessions,
    listChatMessages,
    appendChatMessage,
    clearChatSession
} from '@/api/px/ai/chat';

const inputText = ref('');
const isLoading = ref(false);
const isThinking = ref(false);
const thinkingEnabled = ref(false);
const showSidebar = ref(typeof window !== 'undefined' ? window.innerWidth >= 992 : true);
const chatBodyRef = ref(null);
const models = ref([]);
const selectedModel = ref(null);

const conversations = ref([{ id: Date.now(), sessionId: newSessionId(), title: '新对话', messages: [], loaded: true }]);
const currentConvIndex = ref(0);

const chatHistory = createChatHistoryStore({
    appendMessage: appendChatMessage,
    loadMessages: (sessionId) => listChatMessages(sessionId)
});

const promptSuggestions = [
    { key: 'bookkeeping', label: '午餐花了30块' },
    { key: 'todo', label: '提醒我明天开会' },
    { key: 'diary', label: '今天心情不错' },
    { key: 'analysis', label: '分析本月消费' }
];

const currentMessages = computed(() => {
    return conversations.value[currentConvIndex.value]?.messages || [];
});

const showPendingActions = computed(() => {
    const last = currentMessages.value[currentMessages.value.length - 1];
    return !!last && last.role === 'assistant' && last.pendingAction && !last.planId && !isThinking.value;
});

const bubbleList = computed(() => {
    return currentMessages.value.map((msg) => ({
        key: msg.id,
        planId: msg.planId,
        role: msg.role,
        content: filterInstructionText(msg.content)
    }));
});

function filterInstructionText(content) {
    if (typeof content !== 'string') return content;
    return content
        .replace(/\n?回复“确认”保存，回复“取消”放弃。/g, '')
        .replace(/\[?\s*PENDING_CONFIRM\s*\]?/gi, '')
        .trim();
}

onMounted(async () => {
    try {
        const res = await listModels();
        models.value = res.data || [];
        const defaultModel = models.value.find((m) => m.isDefault === '1');
        if (defaultModel) {
            selectedModel.value = defaultModel.id;
        }
    } catch (e) {
        console.error('获取模型列表失败', e);
    }
    await restoreSessions();
});

// 恢复服务端最近会话；没有历史时保留本地新对话
async function restoreSessions() {
    try {
        const res = await listChatSessions();
        const sessions = res.data || [];
        if (!sessions.length) return;
        conversations.value = sessions.map((s) => ({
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

async function handleSend() {
    const text = inputText.value.trim();
    if (!text || isLoading.value) return;

    inputText.value = '';
    await sendText(text);
}

async function handlePendingAction(action) {
    if (isLoading.value) return;
    clearPendingActions();
    isLoading.value = true;
    isThinking.value = true;

    try {
        const res = action === 'confirm' ? await confirmPendingAction() : await cancelPendingAction();
        isThinking.value = false;
        addMessage('assistant', '');
        await readStreamResponse(res);
    } catch (e) {
        isThinking.value = false;
        addMessage('assistant', '网络请求失败，请稍后重试。');
    } finally {
        isLoading.value = false;
        await scrollToBottom();
    }
}

async function sendText(text) {
    isLoading.value = true;
    isThinking.value = true;

    addMessage('user', text);

    const conv = conversations.value[currentConvIndex.value];
    chatHistory.recordUser(conv.sessionId, text);
    if (conv.messages.filter((m) => m.role === 'user').length === 1) {
        conv.title = text.slice(0, 20) + (text.length > 20 ? '...' : '');
    }

    await scrollToBottom();

    try {
        const history = currentMessages.value.map((msg) => ({
            role: msg.role,
            content: msg.content
        }));
        const res = await chatStream(text, history, selectedModel.value, thinkingEnabled.value);
        isThinking.value = false;
        addMessage('assistant', '');
        await readStreamResponse(res);
    } catch (e) {
        isThinking.value = false;
        addMessage('assistant', '网络请求失败，请稍后重试。');
    } finally {
        isLoading.value = false;
        await scrollToBottom();
    }
}

function addMessage(role, content) {
    const message = {
        id: Date.now() + Math.random(),
        role,
        content,
        pendingAction: false
    };
    conversations.value[currentConvIndex.value].messages.push(message);
    return message;
}

function updateLastAssistant(content) {
    const messages = currentMessages.value;
    const last = messages[messages.length - 1];
    if (last && last.role === 'assistant') {
        last.content = content;
        last.pendingAction = isPendingDraft(content);
    }
}

function clearPendingActions() {
    currentMessages.value.forEach((msg) => {
        msg.pendingAction = false;
    });
}

function isPendingDraft(content) {
    if (typeof content !== 'string') return false;
    const text = content.toUpperCase();
    if (content.includes('草稿已过期') || content.includes('草稿已失效') || content.includes('没有待确认的草稿'))
        return false;
    return text.includes('回复“确认”保存') || text.includes('PENDING_CONFIRM');
}

async function readStreamResponse(response) {
    if (!response.ok || !response.body) {
        updateLastAssistant('抱歉，请求出错了。');
        return;
    }

    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let fullContent = '';
    const parser = createChatStreamParser(
        (text) => {
            fullContent += text;
            updateLastAssistant(fullContent);
        },
        (id) => {
            const last = currentMessages.value[currentMessages.value.length - 1];
            if (last?.role === 'assistant') last.planId = id;
        }
    );
    while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        parser.push(decoder.decode(value, { stream: true }));
        await scrollToBottom();
    }
    parser.push(decoder.decode());
    parser.finish();

    updateLastAssistant(fullContent || '抱歉，AI 暂时无法回复，请稍后再试。');

    const conv = conversations.value[currentConvIndex.value];
    const last = conv.messages[conv.messages.length - 1];
    if (last && last.role === 'assistant') {
        chatHistory.recordAssistant(conv.sessionId, last.content, last.planId);
    }
}

async function scrollToBottom() {
    await nextTick();
    if (chatBodyRef.value) {
        chatBodyRef.value.scrollTop = chatBodyRef.value.scrollHeight;
    }
}

function handlePromptSelect(item) {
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
}

async function switchConversation(index) {
    if (isLoading.value) return;
    currentConvIndex.value = index;
    const conv = conversations.value[index];
    if (conv && !conv.loaded) {
        try {
            const res = await listChatMessages(conv.sessionId);
            conv.messages = (res.data || []).map(toLocalMessage);
        } catch (e) {
            console.warn('会话消息加载失败', e);
            conv.messages = [];
        }
        conv.loaded = true;
        await scrollToBottom();
    }
}

function deleteConversation(index) {
    if (isLoading.value) return;
    if (conversations.value.length <= 1) return;
    const conv = conversations.value[index];
    if (conv && conv.sessionId) {
        clearChatSession(conv.sessionId).catch(() => {});
    }
    conversations.value.splice(index, 1);
    if (currentConvIndex.value >= conversations.value.length) {
        currentConvIndex.value = conversations.value.length - 1;
    }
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

    .conversation-list {
        flex: 1;
        overflow-y: auto;
        padding: 0 8px;
    }

    .conversation-item {
        display: flex;
        align-items: center;
        padding: 10px 12px;
        border-radius: 8px;
        cursor: pointer;
        margin-bottom: 4px;
        transition: background 0.2s;

        &:hover {
            background: var(--el-fill-color);
        }

        &.active {
            background: var(--el-color-primary-light-9);
            color: var(--el-color-primary);
        }

        .conv-icon {
            margin-right: 8px;
            font-size: 16px;
        }

        .conv-title {
            flex: 1;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
            font-size: 14px;
        }

        .conv-delete {
            opacity: 0;
            font-size: 14px;
            color: var(--el-text-color-secondary);
            transition: opacity 0.2s;
        }

        &:hover .conv-delete {
            opacity: 1;
        }
    }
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

    .header-title {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
        margin-left: 4px;
    }
}

.chat-body {
    flex: 1;
    overflow-y: auto;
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

    /* 适配 vue-element-plus-x 实际类名（.elx-welcome / .elx-prompts）至方向 C 亮暗令牌 */
    :deep(.elx-welcome) {
        --elx-welcome-border-radius: var(--pnkx-radius-lg);
        --elx-welcome-padding: 24px;
        --elx-welcome-filled-bg: var(--pnkx-surface);
        --elx-welcome-filled-border: var(--pnkx-border);
        --elx-welcome-title-color: var(--pnkx-text);
        --elx-welcome-description-color: var(--pnkx-text-secondary);
        width: 100%;
        box-sizing: border-box;
        background-color: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        box-shadow: var(--pnkx-shadow-1);

        &.elx-welcome--filled,
        &.elx-welcome--borderless {
            background-color: var(--pnkx-surface);
            border: 1px solid var(--pnkx-border);
        }

        .elx-welcome__content {
            width: 100%;
            min-width: 0;
        }

        .elx-welcome__header {
            flex-wrap: wrap;
            row-gap: 12px;
            column-gap: 16px;
        }

        .elx-welcome__title {
            font-size: 16px;
            font-weight: 600;
            color: var(--pnkx-text);
        }

        .elx-welcome__description {
            font-size: 14px;
            color: var(--pnkx-text-secondary);
            line-height: 1.6;
        }

        .elx-welcome__extra {
            max-width: 100%;
        }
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

.footer-toolbar {
    display: flex;
    align-items: center;
    padding: 0 4px 8px;
}

.sender-wrapper {
    position: relative;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    background: var(--pnkx-surface-muted);
    padding: 8px;
    transition: border-color 0.2s;

    &:focus-within {
        border-color: var(--pnkx-primary);
    }

    :deep(.el-textarea__inner) {
        box-shadow: none;
        background: transparent;
        color: var(--pnkx-text);
        padding: 0 8px;
        font-size: 14px;

        &:focus {
            box-shadow: none;
        }
    }

    .sender-actions {
        display: flex;
        justify-content: flex-end;
        margin-top: 8px;
        padding-right: 8px;
    }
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

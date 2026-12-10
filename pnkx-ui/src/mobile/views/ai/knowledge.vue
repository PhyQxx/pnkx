<template>
    <div class="m-page ai-knowledge">
        <van-nav-bar title="知识问答" left-arrow @click-left="$router.back()" />
        <div class="m-card ai-knowledge__card">
            <van-field v-model="question" rows="2" autosize type="textarea" maxlength="2000" show-word-limit
                       label="问题" placeholder="向知识库提问…" :disabled="streaming" />
            <div class="ai-knowledge__actions">
                <van-button size="small" round type="primary" :loading="streaming" :disabled="!question.trim()"
                            @click="ask">{{ streaming ? '检索中…' : '提问' }}</van-button>
            </div>
            <div v-if="answer" class="ai-knowledge__answer">{{ answer }}</div>
            <div v-if="citations.length" class="ai-knowledge__citations">
                <div class="ai-knowledge__citations-title">来源</div>
                <div v-for="(c, i) in citations" :key="c.citationId" class="ai-knowledge__citation">
                    [{{ i + 1 }}] {{ c.title || (c.sourceType + ' #' + c.sourceId) }}
                </div>
            </div>
        </div>
    </div>
</template>

<script>
import { getToken } from '@/utils/auth'
import { mError } from '@/mobile/utils/ui'

export default {
    name: 'MAiKnowledge',
    data() {
        return { question: '', answer: '', citations: [], streaming: false, abort: null }
    },
    beforeUnmount() { if (this.abort) this.abort.abort() },
    methods: {
        async ask() {
            const question = (this.question || '').trim()
            if (!question || this.streaming) return
            this.streaming = true
            this.answer = ''
            this.citations = []
            this.abort = new AbortController()
            const baseUrl = import.meta.env.VUE_APP_BASE_API
            try {
                const response = await fetch(baseUrl + '/ai/knowledge/ask', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        Authorization: getToken() ? 'Bearer ' + getToken() : ''
                    },
                    body: JSON.stringify({
                        requestId: 'kq-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8),
                        question
                    }),
                    signal: this.abort.signal
                })
                const reader = response.body.getReader()
                const decoder = new TextDecoder()
                let buffer = ''
                while (true) {
                    const { done, value } = await reader.read()
                    if (done) break
                    buffer += decoder.decode(value, { stream: true })
                    for (const line of buffer.split('\n')) {
                        if (!line.startsWith('data:')) continue
                        const payload = line.slice(5).trim()
                        if (!payload || payload === '[DONE]') continue
                        try {
                            const event = JSON.parse(payload)
                            if (event.type === 'result') this.answer = event.data.text || ''
                            else if (event.type === 'citation') this.citations.push(event.data)
                        } catch (e) { /* partial line */ }
                    }
                }
            } catch (e) {
                if (e.name !== 'AbortError') mError('检索失败，请稍后重试')
            } finally {
                this.streaming = false
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.ai-knowledge {
    padding-bottom: 24px;

    &__card {
        margin: 12px 12px 0;
        padding: 12px;
    }

    &__actions {
        margin-top: 10px;
    }

    &__answer {
        margin-top: 12px;
        padding-top: 12px;
        border-top: 1px dashed var(--pnkx-border);
        font-size: 14px;
        line-height: 1.7;
    }

    &__citations {
        margin-top: 10px;
        padding-top: 8px;
        border-top: 1px dashed var(--pnkx-border);
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__citations-title {
        margin-bottom: 4px;
    }

    &__citation {
        padding: 2px 0;
    }
}
</style>

<template>
  <div class="ai-knowledge-page">
    <el-card shadow="never" class="panel-card">
      <template #header>
        <div class="ask-header">
          <span>知识问答</span>
          <span class="ask-scope">公开文章 + 你的笔记与读书摘录</span>
        </div>
      </template>
      <el-input
        v-model="question"
        type="textarea"
        :rows="3"
        maxlength="2000"
        show-word-limit
        placeholder="向知识库提问，例如：pnkx 的设计理念是什么？"
        :disabled="streaming"
      />
      <div class="ask-actions">
        <el-button type="primary" :loading="streaming" :disabled="!question.trim()" @click="ask">
          {{ streaming ? '检索回答中…' : '提问' }}
        </el-button>
        <el-button v-if="streaming" plain @click="stopAsk">停止</el-button>
      </div>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon class="ask-error" />
      <el-empty v-if="!answer && !streaming && !error" description="输入问题开始检索知识库" />
      <div v-if="answer" class="ask-answer">
        <div class="ask-answer__title">回答</div>
        <div class="m-rich-content">{{ answer }}</div>
        <div v-if="citations.length" class="ask-citations">
          <div class="ask-citations__title">来源（点击展开原文，打开前会重新验证权限）</div>
          <div v-for="(c, i) in citations" :key="c.citationId" class="ask-citations__item">
            <span class="ask-citations__index">[{{ i + 1 }}]</span>
            <el-button link type="primary" @click="expandCitation(c)">
              {{ c.title || (c.sourceType + ' #' + c.sourceId) }}
            </el-button>
            <span class="ask-citations__type">{{ sourceLabel(c.sourceType) }}</span>
          </div>
        </div>
        <el-dialog v-model="showExpanded" title="来源原文（已重新验证权限）" width="560px">
          <div class="m-rich-content">{{ expandedContent }}</div>
        </el-dialog>
      </div>
    </el-card>
  </div>
</template>

<script>
import request from '@/utils/request'

export default {
  name: 'AiKnowledge',
  data() {
    return {
      question: '',
      answer: '',
      citations: [],
      expandedContent: '',
      showExpanded: false,
      streaming: false,
      error: '',
      abort: null
    }
  },
  methods: {
    sourceLabel(type) {
      return { blog: '公开文章', note: '我的笔记', book_excerpt: '读书摘录' }[type] || type
    },
    async ask() {
      const question = this.question.trim()
      if (!question || this.streaming) return
      this.streaming = true
      this.answer = ''
      this.citations = []
      this.error = ''
      const baseUrl = import.meta.env.VUE_APP_BASE_API
      const token = localStorage.getItem('Admin-Token') || localStorage.getItem('Token')
      this.abort = new AbortController()
      try {
        const response = await fetch(baseUrl + '/ai/knowledge/ask', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: token ? 'Bearer ' + token : ''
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
          const lines = buffer.split('\n')
          buffer = lines.pop() || ''
          for (const line of lines) {
            if (!line.startsWith('data:')) continue
            const payload = line.slice(5).trim()
            if (!payload || payload === '[DONE]') continue
            let event
            try {
              event = JSON.parse(payload)
            } catch (e) {
              continue
            }
            if (event.type === 'result') {
              this.answer = event.data.text || ''
            } else if (event.type === 'citation') {
              this.citations.push(event.data)
            } else if (event.type === 'error') {
              this.error = event.data.message || '检索回答失败'
            }
          }
        }
      } catch (e) {
        if (e.name !== 'AbortError') {
          this.error = '网络请求失败，请稍后重试'
        }
      } finally {
        this.streaming = false
      }
    },
    async expandCitation(citation) {
      try {
        const res = await request({
          url: `/ai/knowledge/citations/${citation.citationId}`,
          method: 'get'
        })
        this.expandedContent = res.data.content || '（无内容）'
        this.showExpanded = true
      } catch (e) {
        this.$modal.msgError('来源已失效或不可访问')
      }
    },
    stopAsk() {
      if (this.abort) this.abort.abort()
    }
  }
}
</script>

<style lang="scss" scoped>
.ai-knowledge-page {
  max-width: 860px;
  margin: 0 auto;
  padding: 20px;
}

.panel-card {
  margin-bottom: 16px;
}

.ask-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.ask-scope {
  font-size: 12px;
  color: var(--pnkx-text-secondary);
}

.ask-actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.ask-error {
  margin-top: 12px;
}

.ask-answer {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed var(--pnkx-border);

  &__title {
    font-weight: 600;
    margin-bottom: 6px;
  }
}

.ask-citations {
  margin-top: 12px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--pnkx-surface-muted, rgba(0, 0, 0, 0.03));

  &__title {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    margin-bottom: 6px;
  }

  &__item {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 3px 0;
  }

  &__index {
    color: var(--pnkx-text-secondary);
    font-size: 13px;
  }

  &__type {
    font-size: 12px;
    color: var(--pnkx-text-muted);
  }
}
</style>

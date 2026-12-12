<template>
  <div class="x-markdown-container">
    <!-- html 来自 renderSafeMarkdown（marked + DOMPurify 消毒），可安全使用 v-html -->
    <div class="x-markdown" v-html="html"></div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { renderSafeMarkdown } from '@/utils/markdown'

const props = defineProps({
  content: {
    type: String,
    default: ''
  }
})

// 对内容进行预处理，确保 Markdown 标签识别正确
const processedContent = computed(() => {
  if (!props.content) return ''

  // 1. 处理可能出现的转义换行符
  let text = props.content.replace(/\\n/g, '\n')

  // 2. 块级标记"挤"在文字末尾时补换行（针对 AI 输出有时会挤在一起的情况）
  // 例如：把 "文本### 标题" 修复为 "文本\n### 标题"
  // 只处理同一行内紧贴文字的标记：不拆多级标题、不拆行内强调（**加粗** / *斜体*）、不在正常列表项之间插入空行。
  text = text.replace(/([^\n#])(#{1,6}\s)/g, '$1\n$2')
  text = text.replace(/([^\n*+-])([-+]\s)/g, '$1\n$2')
  text = text.replace(/([^\n])(\d+\.\s)/g, '$1\n$2')

  return text
})

// AI 分析/报告文本统一走项目唯一的 Markdown 渲染入口，与聊天消息、移动端报告保持一致
const html = computed(() => {
  try {
    return renderSafeMarkdown(processedContent.value)
  } catch (e) {
    console.error('Markdown 渲染失败:', e)
    return ''
  }
})
</script>

<style lang="scss" scoped>
.x-markdown-container {
  font-size: 15px; /* 基础字号 */
  line-height: 1.8; /* 行高优化 */
  color: var(--pnkx-text);
  background: transparent;
  word-break: break-word;

  :deep(p) {
    margin: 8px 0 12px;
    &:last-child { margin-bottom: 0; }
  }

  :deep(h1), :deep(h2), :deep(h3), :deep(h4), :deep(h5), :deep(h6) {
    margin-top: 20px;
    margin-bottom: 12px;
    font-weight: 600;
    line-height: 1.4;
    color: var(--pnkx-text);
  }

  :deep(h1) { font-size: 1.5em; }
  :deep(h2) { font-size: 1.3em; }
  :deep(h3) { font-size: 1.15em; }
  :deep(h4), :deep(h5), :deep(h6) { font-size: 1em; }

  :deep(ul), :deep(ol) {
    padding-left: 24px;
    margin: 0 0 12px;
  }

  :deep(li) {
    margin-bottom: 6px;
  }

  :deep(table) {
    width: 100%;
    border-collapse: collapse;
    margin-bottom: 16px;

    th, td {
      border: 1px solid var(--el-border-color-lighter);
      padding: 8px 12px;
    }

    th {
      background: var(--el-fill-color-light);
    }
  }

  :deep(blockquote) {
    margin: 12px 0;
    padding: 8px 16px;
    border-left: 4px solid var(--el-border-color);
    color: var(--el-text-color-secondary);
    background: var(--el-fill-color-blank);
  }

  :deep(pre) {
    max-width: 100%;
    overflow-x: auto;
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-md);
    padding: 12px 14px;

    code {
      background: transparent;
      color: var(--pnkx-text);
      padding: 0;
    }
  }

  :deep(code) {
    background: var(--pnkx-primary-soft);
    color: var(--pnkx-primary);
    border-radius: 4px;
    padding: 2px 6px;
    font-size: 13px;
  }

  :deep(a) {
    color: var(--pnkx-primary);
  }

  :deep(img) {
    max-width: 100%;
  }

  :deep(hr) {
    border: 0;
    border-top: 1px solid var(--pnkx-border);
    margin: 16px 0;
  }
}
</style>

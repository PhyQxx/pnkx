<!-- eslint-disable vue/no-mutating-props -->
<template>
  <section class="preview-area" aria-label="笔记编辑区" v-loading="loading">
    <div v-if="showBack || (activeType === 'note' && editor)" class="note-command-bar">
      <el-button v-if="showBack" class="back-list-btn" icon="ArrowLeft" text @click="$emit('back-to-list')">
        返回目录
      </el-button>
      <span v-if="updatedAt" class="note-updated">
        <el-icon aria-hidden="true"><Clock /></el-icon>
        <span>{{ note.updateTime ? '更新于' : '创建于' }} {{ updatedAt }}</span>
      </span>
      <div v-if="activeType === 'note' && editor" class="note-actions">
        <el-tag v-if="readOnly" size="small" type="warning" effect="plain">只读共享</el-tag>
        <template v-else>
          <el-popover v-if="!note.shared" placement="bottom-end" trigger="click" :width="156">
            <template #reference>
              <el-button icon="Sort" aria-label="排序">排序</el-button>
            </template>
            <label class="note-order">
              排序
              <input v-model="note.order" type="number" placeholder="排序" />
            </label>
          </el-popover>
          <el-button type="primary" title="保存（Ctrl / ⌘ + S）" @click="$emit('save')">保存</el-button>
        </template>
      </div>
    </div>

    <div v-if="saveError" class="save-error-bar">
      <el-alert :title="saveError" type="error" :closable="false" show-icon>
        <template #default>
          <el-button size="small" type="primary" plain @click="$emit('save')">重试保存</el-button>
        </template>
      </el-alert>
    </div>

    <div v-if="activeType !== 'note' && !loading" class="empty-preview">
      <span class="empty-icon" aria-hidden="true"><el-icon><Notebook /></el-icon></span>
      <p>选择一篇笔记</p>
    </div>

    <div v-else-if="activeType === 'note' && editor" class="note-paper">
      <input
        v-model="note.title"
        :readonly="readOnly"
        placeholder="输入笔记标题..."
        aria-label="笔记标题"
        class="title-input"
      />
      <div v-if="readOnly" class="read-only-content">
        <article v-if="note.richText" v-html="safeHtml" />
        <pre v-else>{{ note.content }}</pre>
      </div>
      <div v-else class="editor-wrapper">
        <editor :key="note.id" v-model="note.richText" />
      </div>
    </div>
  </section>
</template>

<script>
import DOMPurify from 'dompurify'
import Editor from '@/components/Editor'

export default {
  name: 'NoteEditor',
  components: { Editor },
  emits: ['save', 'back-to-list'],
  props: {
    readOnly: { type: Boolean, default: false },
    showBack: { type: Boolean, default: false },
    saveError: { type: String, default: '' },
    activeType: { type: String, default: '' },
    editor: { type: Boolean, default: true },
    note: { type: Object, required: true },
    loading: { type: Boolean, default: false }
  },
  computed: {
    safeHtml() { return DOMPurify.sanitize(this.note.richText || '') },
    updatedAt() { return this.note.updateTime || this.note.createTime }
  }
}
</script>

<style lang="scss" scoped>
.preview-area {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: var(--pnkx-surface);
  color: var(--pnkx-text);
  container-type: inline-size;
}

.note-command-bar {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  min-height: 59px;
  padding: 9px 18px;
  border-bottom: 1px solid var(--pnkx-border);
}

.back-list-btn {
  padding-inline: 4px;
}

.note-updated {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: var(--pnkx-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;

  .el-icon { flex: none; }
}

.note-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;

  .el-button + .el-button { margin-left: 0; }
}

.note-order {
  display: grid;
  gap: 6px;
  color: var(--pnkx-text-secondary);
  font-size: 13px;

  input {
    min-width: 0;
    padding: 6px 8px;
    border: 1px solid var(--pnkx-border);
    border-radius: 6px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text);
    font: inherit;
  }
}

.save-error-bar {
  flex: none;
  padding: 10px 18px 0;
}

.note-paper {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  width: min(100%, 960px);
  margin: 0 auto;
  padding: clamp(14px, 4cqw, 42px) clamp(12px, 4cqw, 42px) 0;
  box-sizing: border-box;
}

.title-input {
  flex: none;
  width: 100%;
  margin-bottom: 16px;
  padding: 4px 0 7px;
  border: 0;
  border-bottom: 1px solid transparent;
  border-radius: 0;
  background: transparent;
  color: var(--pnkx-text);
  font: inherit;
  font-size: clamp(22px, 4cqw, 34px);
  font-weight: 700;
  text-overflow: ellipsis;

  &:focus-visible {
    outline: none;
    border-bottom-color: var(--pnkx-primary);
  }
}

.read-only-content {
  min-height: 0;
  overflow: auto;
  overflow-wrap: anywhere;
  border-top: 1px solid var(--pnkx-border);
  padding-block: 16px 24px;
  line-height: 1.75;

  pre { white-space: pre-wrap; font: inherit; }
  :deep(img) { max-width: 100%; }
}

.editor-wrapper {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;

  :deep(.ql-toolbar.ql-snow) {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    flex: none;
    gap: 4px;
    padding: 6px;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-md);
    background: var(--pnkx-surface-muted);
    z-index: 1;
  }

  :deep(.ql-toolbar .ql-formats) { margin: 0; }
  :deep(.ql-toolbar .ql-picker.ql-size),
  :deep(.ql-toolbar .ql-picker.ql-header) { width: 68px; }
  :deep(.ql-toolbar .ql-picker.ql-font) { width: 84px; }
  :deep(.ql-toolbar button) { width: 26px; }
  :deep(.ql-toolbar button),
  :deep(.ql-toolbar .ql-picker-label) { border-radius: 4px; }
  :deep(.ql-toolbar button:focus-visible),
  :deep(.ql-toolbar .ql-picker-label:focus-visible) {
    outline: 2px solid var(--pnkx-primary);
    outline-offset: -2px;
  }

  :deep(.ql-container.ql-snow) {
    flex: 1;
    min-height: 0;
    border: 0;
    font-family: inherit;
    font-size: 15px;
  }

  :deep(.ql-editor) {
    padding: 16px 0 32px;
    line-height: 1.75;
    overscroll-behavior: contain;
  }

  :deep(.ql-editor.ql-blank::before) {
    left: 0;
    color: var(--pnkx-text-muted);
  }
}

.empty-preview {
  display: grid;
  flex: 1;
  place-content: center;
  justify-items: center;
  gap: 12px;
  padding: 16px;
  color: var(--pnkx-text-secondary);

  p { margin: 0; }
}

.empty-icon {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  border-radius: 16px;
  background: var(--pnkx-primary-soft);
  color: var(--pnkx-primary);
  font-size: 27px;
}

@container (max-width: 500px) {
  .note-command-bar { padding-inline: 12px; }
  .note-updated { display: none; }
  .editor-wrapper :deep(.ql-toolbar button) { width: 30px; height: 28px; }
}
</style>

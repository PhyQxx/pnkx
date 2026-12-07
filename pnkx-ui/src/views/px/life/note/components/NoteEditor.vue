<!-- eslint-disable vue/no-mutating-props -->
<!--
 * @Author: PHY
 * @Description: 笔记编辑预览区（标题/排序/富文本/保存）—— 从 index.vue 拆出
 * 说明：note 对象按引用与父组件共享，字段就地编辑并触发父组件自动保存
-->
<template>
  <main class="preview-area" v-loading="loading">
    <div class="preview-content">
      <!-- 窄屏返回目录栏 -->
      <div v-if="showBack" class="narrow-bar">
        <el-button size="small" icon="ArrowLeft" class="back-list-btn" @click="$emit('back-to-list')">
          返回目录
        </el-button>
        <el-tag v-if="readOnly" size="small" type="warning" effect="plain">只读共享</el-tag>
      </div>

      <!-- 保存失败提示（保留本地编辑内容） -->
      <div v-if="saveError" class="save-error-bar">
        <el-alert :title="saveError" type="error" :closable="false" show-icon>
          <template #default>
            <el-button size="small" type="primary" plain @click="$emit('save')">重试保存</el-button>
          </template>
        </el-alert>
      </div>

      <!-- 文件夹/未选中笔记空状态：展示最近笔记与新建入口 -->
      <div v-if="activeType !== 'note'" class="empty-preview">
        <svg-icon icon-class="文件夹" class="preview-empty-icon" />
        <p class="empty-title">选择一个笔记开始编辑</p>
        <el-button type="primary" icon="Plus" @click="$emit('create-note')">新建笔记</el-button>
        <div v-if="recentNotes.length" class="recent-notes">
          <div class="recent-notes__label">当前目录笔记</div>
          <div class="recent-notes__grid">
            <button
              v-for="item in recentNotes"
              :key="item.id"
              type="button"
              class="recent-note-card"
              @click="$emit('select-recent', item)"
            >
              <span class="recent-note-card__title">{{ item.title || '无标题笔记' }}</span>
              <span class="recent-note-card__time">{{ item.updateTime || item.createTime || '' }}</span>
            </button>
          </div>
        </div>
      </div>

      <!-- 笔记编辑区 -->
      <template v-else-if="activeType === 'note' && editor">
        <div class="note-header-bar">
          <input
            v-model="note.title"
            :readonly="readOnly"
            placeholder="输入笔记标题..."
            class="title-input"
          />
          <el-tag v-if="readOnly" size="small" type="warning" effect="plain" class="readonly-badge">
            只读共享
          </el-tag>
          <input
            v-if="!note.shared"
            v-model="note.order"
            placeholder="排序"
            class="order-input"
            type="number"
          />
          <el-button v-if="!readOnly" size="small" type="primary" plain @click="$emit('save')">
            保存
          </el-button>
        </div>
        <div class="editor-wrapper">
          <div v-if="readOnly" class="read-only-content">
            <article v-if="note.richText" v-html="safeHtml" />
            <pre v-else>{{ note.content }}</pre>
          </div>
          <editor
            v-else
            :key="note.id"
            ref="editor"
            height="100%"
            v-model="note.richText"
          />
        </div>

        <!-- 浮动保存按钮 -->
        <div v-if="!readOnly" class="fab-save" @click="$emit('save')" title="保存 (Ctrl/Cmd+S)">
          <svg-icon icon-class="保存" />
        </div>
      </template>
    </div>
  </main>
</template>

<script>
import DOMPurify from 'dompurify'
import Editor from '@/components/Editor'

export default {
  name: 'NoteEditor',
  components: { Editor },
  emits: ['save', 'back-to-list', 'select-recent', 'create-note'],
  computed: {
    safeHtml() { return DOMPurify.sanitize(this.note.richText || '') }
  },
  props: {
    readOnly: { type: Boolean, default: false },
    showBack: { type: Boolean, default: false },
    saveError: { type: String, default: '' },
    recentNotes: { type: Array, default: () => [] },
    // 当前选中项类型：folder 显示空状态，note 显示编辑器
    activeType: { type: String, default: '' },
    // 是否挂载编辑器（父组件控制重载场景）
    editor: { type: Boolean, default: true },
    // 笔记对象（按引用共享，就地编辑）
    note: { type: Object, required: true },
    loading: { type: Boolean, default: false }
  }
}
</script>

<style lang="scss" scoped>
.narrow-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  background: var(--pnkx-surface);
  border-bottom: 1px solid var(--pnkx-border);
}

.save-error-bar {
  padding: 10px 16px 0;
  background: var(--pnkx-surface);
}

.readonly-badge {
  align-self: center;
  flex-shrink: 0;
}

.read-only-content {
  height: 100%;
  overflow: auto;
  overflow-wrap: anywhere;
  line-height: 1.75;
  color: var(--pnkx-text);
}
.read-only-content pre { white-space: pre-wrap; color: var(--pnkx-text); }
.read-only-content :deep(img) { max-width: 100%; }
.preview-area {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--pnkx-surface);
}

.preview-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
}

.empty-preview {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px;
  color: var(--pnkx-text-secondary);
  gap: 12px;

  .preview-empty-icon {
    font-size: 64px;
    opacity: 0.25;
  }

  .empty-title {
    margin: 0;
    font-size: var(--text-base);
    color: var(--pnkx-text);
  }
}

.recent-notes {
  width: 100%;
  max-width: 560px;
  margin-top: 12px;

  &__label {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    margin-bottom: 8px;
  }

  &__grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
    gap: 10px;
  }
}

.recent-note-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding: 10px 12px;
  border-radius: var(--pnkx-radius-md, 8px);
  border: 1px solid var(--pnkx-border);
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text);
  cursor: pointer;
  text-align: left;
  transition: border-color 0.16s, background-color 0.16s;

  &:hover {
    border-color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
  }

  &__title {
    font-size: 13px;
    font-weight: 600;
    width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__time {
    font-size: 11px;
    color: var(--pnkx-text-secondary);
    font-variant-numeric: tabular-nums;
  }
}

.note-header-bar {
  display: flex;
  gap: var(--space-4);
  padding: 24px 32px var(--space-4);
  background: var(--bg-card);
  border-bottom: 1px solid var(--border-primary);

  .title-input {
    flex: 1;
    font-size: var(--text-2xl);
    font-weight: var(--font-semibold);
    color: var(--text-primary);
    border: none;
    background: transparent;
    padding: var(--space-2) 0;
    border-bottom: 2px solid transparent;
    transition: all var(--duration-normal) var(--ease-default);

    &::placeholder {
      color: var(--text-tertiary);
    }

    &:focus {
      outline: none;
      border-bottom-color: var(--color-primary);
    }
  }

  .order-input {
    width: 80px;
    font-size: var(--text-sm);
    color: var(--text-secondary);
    border: none;
    background: var(--bg-hover);
    padding: var(--space-2) var(--space-3);
    border-radius: var(--radius-sm);
    text-align: center;

    &:focus {
      outline: none;
      box-shadow: 0 0 0 2px rgba(64, 158, 255, 0.2);
    }
  }
}

.editor-wrapper {
  flex: 1;
  padding: var(--space-4) 32px 32px;
  background: var(--bg-card);
  overflow: hidden;
}

// 浮动保存按钮
.fab-save {
  position: fixed;
  right: 32px;
  bottom: 32px;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: var(--color-primary);
  color: white;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: var(--shadow-lg);
  cursor: pointer;
  transition: all var(--duration-normal) var(--ease-default);
  z-index: 100;

  .svg-icon {
    font-size: var(--text-xl);
  }

  &:hover {
    transform: scale(1.1) rotate(5deg);
    box-shadow: var(--shadow-lg);
  }

  &:active {
    transform: scale(0.95);
  }
}
</style>

<!-- eslint-disable vue/no-mutating-props -->
<template>
  <div class="detail-panel">
    <div class="detail-header">
      <el-button text class="detail-back" icon="ArrowLeft" @click="$emit('close')">{{ backLabel }}</el-button>
      <div v-if="!readOnly" class="detail-actions">
        <el-button size="small" icon="Bell" :disabled="!toDoDetails.planEndTime" @click="$emit('open-reminder')">
          设置提醒
        </el-button>
        <el-button size="small" type="danger" plain icon="Delete" @click="$emit('delete')">删除</el-button>
        <el-button
          size="small"
          type="primary"
          :loading="saving"
          :disabled="!toDoDetails.content?.trim()"
          @click="$emit('save')"
        >
          保存
        </el-button>
      </div>
    </div>

    <div v-if="readOnly" class="detail-body read-only">
      <h2>{{ toDoDetails.content }}</h2>
      <div class="read-only-meta">
        <span class="state-label" :class="{ 'is-complete': toDoDetails.status }">
          {{ toDoDetails.status ? '已完成' : '未完成' }}
        </span>
        <span v-if="toDoDetails.planEndTime">到期 {{ toDoDetails.planEndTime }}</span>
        <span v-if="toDoDetails.priority">优先级 {{ priorityLabels[toDoDetails.priority] }}</span>
        <el-tag v-for="tag in toDoDetails.label" :key="tag" type="info">{{ tag }}</el-tag>
      </div>
      <div v-if="toDoDetails.remark" class="markdown-body" v-html="sanitizeHtml(toDoDetails.remark)"></div>
    </div>

    <form v-else class="detail-body" @submit.prevent="$emit('save')">
      <label class="detail-field-label" for="todo-detail-title">待办标题</label>
      <input
        id="todo-detail-title"
        v-model="toDoDetails.content"
        class="detail-title-input"
        placeholder="输入待办标题"
      />

      <div class="detail-props">
        <div class="detail-field">
          <span class="detail-field-label">状态</span>
          <div class="status-control">
            <el-switch v-model="toDoDetails.status" aria-label="待办完成状态" />
            <span class="state-label" :class="{ 'is-complete': toDoDetails.status }">
              {{ toDoDetails.status ? '已完成' : '未完成' }}
            </span>
          </div>
        </div>

        <div class="detail-field">
          <div class="detail-field-heading">
            <label class="detail-field-label" for="todo-detail-performer">执行者</label>
            <assignment-history
              v-if="toDoDetails.id"
              :key="toDoDetails.id"
              type="todo"
              :source-id="toDoDetails.id"
              @changed="toDoDetails.performer = String($event).split(',').map(Number)"
            />
          </div>
          <el-select
            id="todo-detail-performer"
            v-model="toDoDetails.performer"
            :disabled="!!toDoDetails.id"
            multiple
            placeholder="未分配"
            size="small"
            class="detail-select"
          >
            <el-option
              v-for="item in userList"
              :key="item.userId"
              :label="item.nickName"
              :value="item.userId"
            />
          </el-select>
        </div>

        <div class="detail-field detail-field--dates">
          <span class="detail-field-label">计划时间</span>
          <div v-if="hasPartialPlan" class="detail-date-pair">
            <el-date-picker
              v-for="(placeholder, index) in ['开始日期', '结束日期']"
              :key="placeholder"
              :model-value="time[index]"
              type="datetime"
              format="YYYY-MM-DD HH:mm"
              :placeholder="placeholder"
              :aria-label="placeholder"
              size="small"
              class="detail-select"
              @update:model-value="updatePlanDate(index, $event)"
            />
          </div>
          <el-date-picker
            v-else
            v-model="timeModel"
            type="datetimerange"
            format="YYYY-MM-DD HH:mm"
            :shortcuts="pickerOptions.shortcuts"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            aria-label="待办计划时间"
            size="small"
            class="detail-select"
          />
        </div>

        <div class="detail-field detail-field--tags">
          <label class="detail-field-label" for="todo-detail-tag">标签</label>
          <div class="detail-tags">
            <el-tag
              v-for="(tag, index) in toDoDetails.label"
              :key="tag"
              :type="tagTypes[index % tagTypes.length] || 'primary'"
              size="small"
              closable
              @close="handleDeleteLabel(tag)"
            >
              {{ tag }}{{ tag === '采购' ? ' · 固定' : '' }}
            </el-tag>
            <el-select
              id="todo-detail-tag"
              v-model="newLabel"
              filterable
              allow-create
              default-first-option
              placeholder="添加标签"
              size="small"
              class="tag-select"
              @change="handleChangeLabel"
            >
              <el-option
                v-for="tag in [...new Set(['采购', ...labelOptions])]"
                :key="tag"
                :label="tag"
                :value="tag"
              />
            </el-select>
          </div>
        </div>

        <div class="detail-field">
          <label class="detail-field-label" for="todo-detail-priority">优先级</label>
          <el-select id="todo-detail-priority" v-model="toDoDetails.priority" size="small" class="detail-select">
            <el-option v-for="(label, value) in priorityLabels" :key="value" :value="value" :label="label" />
          </el-select>
        </div>
      </div>

      <todo-shopping
        v-if="toDoDetails.id && (toDoDetails.label || []).includes('采购')"
        :todo-id="toDoDetails.id"
        :completed="!!toDoDetails.status"
        @completed="toDoDetails.status = true; toDoDetails.kanbanStatus = 2"
      />

      <section class="detail-notes" aria-labelledby="todo-note-heading">
        <h2 id="todo-note-heading">备注</h2>
        <editor v-model="toDoDetails.remark" height="clamp(180px, 25dvh, 280px)" />
      </section>
    </form>
  </div>
</template>

<script>
/* eslint-disable vue/no-mutating-props */
import TodoShopping from '@/components/TodoShopping.vue'
import Editor from '@/components/Editor'
import { sanitizeHtml } from '@/utils/sanitizeHtml'
import { priorityLabels } from '../priorities'

export default {
  name: 'TodoDetail',
  components: { Editor, TodoShopping },
  emits: ['close', 'save', 'delete', 'open-reminder', 'update:time'],
  props: {
    toDoDetails: { type: Object, required: true },
    time: { type: Array, default: () => [] },
    labelOptions: { type: Array, default: () => [] },
    userList: { type: Array, default: () => [] },
    tagTypes: { type: Array, default: () => [] },
    pickerOptions: { type: Object, default: () => ({}) },
    readOnly: Boolean,
    saving: Boolean,
    backLabel: { type: String, default: '返回列表' }
  },
  data() {
    return { newLabel: '', priorityLabels }
  },
  computed: {
    hasPartialPlan() {
      return Boolean(this.toDoDetails.planStartTime) !== Boolean(this.toDoDetails.planEndTime)
    },
    timeModel: {
      get() {
        return this.time
      },
      set(value) {
        this.$emit('update:time', value || [])
      }
    }
  },
  methods: {
    sanitizeHtml,
    updatePlanDate(index, value) {
      const time = [...this.time]
      time[index] = value
      this.$emit('update:time', time)
    },
    handleChangeLabel(value) {
      if (value && !this.toDoDetails.label.includes(value)) this.toDoDetails.label.push(value)
      this.newLabel = ''
    },
    handleDeleteLabel(tag) {
      this.toDoDetails.label.splice(this.toDoDetails.label.indexOf(tag), 1)
    }
  }
}
</script>

<style lang="scss" scoped>
.detail-panel {
  min-width: 0;
}

.detail-header,
.detail-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.detail-header {
  position: sticky;
  top: 0;
  z-index: 2;
  justify-content: space-between;
  padding: 11px 14px;
  border-bottom: 1px solid var(--pnkx-border);
  background: var(--pnkx-surface);

  .detail-back { padding-inline: 6px; }
}

.detail-actions {
  .el-button { margin-left: 0; }
}

.detail-body {
  display: grid;
  gap: 8px;
  padding: 18px 20px 22px;
}

.detail-field-label {
  color: var(--pnkx-text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.detail-title-input {
  width: 100%;
  min-width: 0;
  padding: 8px 10px;
  border: 1px solid var(--pnkx-border);
  border-radius: 8px;
  background: var(--pnkx-surface);
  color: var(--pnkx-text);
  font-size: 20px;
  font-weight: 650;
  line-height: 1.4;

  &:focus {
    border-color: var(--el-color-primary);
    outline: 2px solid var(--pnkx-primary-soft);
  }
}

.detail-props {
  display: grid;
  gap: 12px 16px;
  margin: 6px 0 8px;
  padding: 12px;
  border: 1px solid var(--pnkx-border-soft);
  border-radius: 8px;
  background: var(--pnkx-surface-muted);
}

.detail-field {
  display: grid;
  gap: 5px;
  align-content: start;
  min-width: 0;
}

.detail-field-heading,
.detail-tags,
.status-control,
.read-only-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  min-height: 20px;
}

.detail-field-heading {
  justify-content: space-between;

  .el-button {
    height: auto;
    min-height: 20px;
    padding: 0;
    color: var(--el-color-primary);
    font-size: 12px;
  }
}

.detail-field :deep(.detail-select) {
  --el-date-editor-datetimerange-width: 100%;
  width: 100%;
}

.detail-date-pair {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 145px), 1fr));
  gap: 6px;
}

.detail-field :deep(.el-select__wrapper) { min-width: 0; }

.detail-field :deep(.el-select__placeholder.is-transparent) {
  opacity: 1 !important;
  visibility: visible !important;
}

.tag-select {
  flex: 1 1 110px;
  max-width: 170px;
}

.state-label {
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--pnkx-warning-soft);
  color: var(--pnkx-warning);
  font-size: 12px;
  font-weight: 600;

  &.is-complete {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
  }
}

.detail-notes {
  min-width: 0;

  h2 {
    margin: 0 0 8px;
    color: var(--pnkx-text);
    font-size: 14px;
    font-weight: 650;
  }

  :deep(.ql-toolbar.ql-snow) {
    border-color: var(--pnkx-border);
    border-radius: 8px 8px 0 0;
    background: var(--pnkx-surface-muted);
  }

  :deep(.ql-container.ql-snow) {
    border-color: var(--pnkx-border);
    border-radius: 0 0 8px 8px;
    color: var(--pnkx-text);
  }

  :deep(.ql-snow .ql-picker),
  :deep(.ql-editor.ql-blank::before) { color: var(--pnkx-text-secondary); }
  :deep(.ql-snow .ql-stroke) { stroke: var(--pnkx-text-secondary); }
  :deep(.ql-snow .ql-fill) { fill: var(--pnkx-text-secondary); }
  :deep(.ql-snow .ql-picker-options) {
    background: var(--pnkx-surface);
    border-color: var(--pnkx-border);
  }
}

.read-only {
  overflow-wrap: anywhere;

  h2 {
    margin: 0;
    font-size: 20px;
  }

  .read-only-meta {
    color: var(--pnkx-text-secondary);
    font-size: 13px;
  }
}

@container todo-detail (min-width: 410px) {
  .detail-props { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); }
  .detail-field--dates,
  .detail-field--tags { grid-column: 1 / -1; }
}

@container todo-detail (min-width: 615px) {
  .detail-props { grid-template-columns: minmax(0, 1.45fr) minmax(0, 1fr); }
  .detail-field--dates,
  .detail-field--tags { grid-column: auto; }
}

@container todo-detail (max-width: 409px) {
  .detail-body { padding-inline: 12px; }
}
</style>

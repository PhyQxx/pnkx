<!-- eslint-disable vue/no-mutating-props -->
<template>
  <div class="todo-list-panel" :class="{ 'is-compact': compact }">
    <section
      v-for="section in sections"
      :key="section.finished"
      class="todo-list-section"
    >
      <div class="list-header">
        <span class="list-icon" :class="{ 'is-finished': section.finished }">
          <el-icon v-if="section.finished"><CircleCheck /></el-icon>
          <el-icon v-else><List /></el-icon>
        </span>
        <h2 class="list-heading" :class="{ 'todo-list-heading': !section.finished }" tabindex="-1">
          {{ section.title }}
        </h2>
        <span class="list-count pnkx-tabular">{{ section.count }}</span>
      </div>
      <form v-if="!section.finished && canAdd" class="todo-composer" @submit.prevent="submitTodo">
        <div class="composer-row">
          <input
            v-model="toDoForm.content"
            class="todo-input"
            placeholder="输入待办标题"
            aria-label="新待办标题"
          />
          <el-button
            native-type="button"
            :type="showDate ? 'primary' : 'default'"
            :plain="showDate"
            :aria-expanded="showDate"
            aria-label="选择计划时间"
            title="选择计划时间"
            icon="Calendar"
            @click="showDate = !showDate"
          />
          <el-button
            native-type="submit"
            type="primary"
            :loading="addButtonLoading"
            :disabled="!toDoForm.content.trim()"
          >
            新建
          </el-button>
        </div>
        <el-date-picker
          v-if="showDate"
          v-model="toDoForm.time"
          type="datetimerange"
          format="YYYY-MM-DD HH:mm"
          :shortcuts="pickerOptions.shortcuts"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          aria-label="新待办的计划时间"
          class="composer-date"
        />
      </form>
      <ul v-if="section.items.length" class="todo-items" :class="{ 'todo-items--finished': section.finished }">
        <li
          v-for="item in section.items"
          :key="item.id"
          class="todo-row"
          :class="{ 'is-selected': isSelected(item), 'is-finished': section.finished }"
          @contextmenu.prevent.stop="$emit('contextmenu', $event, item)"
        >
          <button
            v-if="canEdit"
            type="button"
            class="status-button"
            :aria-label="section.finished ? '标记未完成：' + item.content : '标记完成：' + item.content"
            @click="$emit('change-status', item)"
          >
            <span class="status-circle">
              <el-icon><Check /></el-icon>
            </span>
          </button>
          <button
            type="button"
            class="todo-row-open"
            :data-todo-id="item.id"
            :aria-current="isSelected(item) ? 'true' : undefined"
            @click="$emit('open', item)"
          >
            <span class="row-copy">
              <span class="row-title">
                <span
                  v-if="item.priority > 0"
                  class="priority-dot"
                  :class="'priority-' + item.priority"
                  :title="priorityLabels[item.priority]"
                />
                {{ item.content }}
              </span>
              <span v-if="item.label || taskTime(item, section.finished)" class="row-meta">
                <span
                  v-for="(tag, index) in tagsFor(item.label)"
                  :key="tag"
                  class="mini-tag"
                  :class="tagTypes[index % tagTypes.length]"
                >{{ tag }}</span>
                <span v-if="taskTime(item, section.finished)" class="row-time pnkx-tabular">
                  <el-icon><Clock /></el-icon>
                  {{ taskTime(item, section.finished) }}
                </span>
              </span>
            </span>
            <el-icon class="row-arrow"><ArrowRight /></el-icon>
          </button>
        </li>
      </ul>
      <div v-else class="todo-empty">
        <span>{{ section.finished ? '暂无已完成待办' : (hasActiveFilter ? '没有符合条件的待办' : '暂无未完成待办') }}</span>
        <el-button v-if="!section.finished && hasActiveFilter" link type="primary" @click="$emit('clear-filter')">
          清空筛选
        </el-button>
      </div>
      <pagination
        v-if="section.finished && total > 0"
        v-model:limit="finishParams.pageSize"
        v-model:page="finishParams.pageNum"
        :total="total"
        :layout="compact ? 'prev, pager, next' : 'sizes, prev, pager, next, jumper'"
        :pager-count="5"
        :auto-scroll="false"
        @pagination="changeFinishedPage"
      />
    </section>
  </div>
</template>

<script>
import Pagination from '@/components/Pagination'

export default {
  name: 'TodoListPanel',
  components: { Pagination },
  emits: ['add', 'open', 'contextmenu', 'change-status', 'refresh-finish', 'clear-filter'],
  props: {
    toDoForm: { type: Object, required: true },
    finishParams: { type: Object, required: true },
    noFinishList: { type: Array, default: () => [] },
    finishList: { type: Array, default: () => [] },
    total: { type: Number, default: 0 },
    tagTypes: { type: Array, default: () => [] },
    pickerOptions: { type: Object, default: () => ({}) },
    addButtonLoading: Boolean,
    canAdd: Boolean,
    canEdit: Boolean,
    hasActiveFilter: Boolean,
    compact: Boolean,
    selectedId: { type: [String, Number], default: null }
  },
  data() {
    return {
      showDate: false,
      priorityLabels: { 1: '低', 2: '中', 3: '高', 4: '紧急' }
    }
  },
  computed: {
    sections() {
      return [
        { title: '未完成', count: this.noFinishList.length, items: this.noFinishList, finished: false },
        { title: '已完成', count: this.total, items: this.finishList, finished: true }
      ]
    }
  },
  watch: {
    toDoForm() {
      this.showDate = false
    }
  },
  methods: {
    changeFinishedPage() {
      const items = this.$el.querySelector('.todo-items--finished')
      if (items) items.scrollTop = 0
      this.$emit('refresh-finish')
    },
    isSelected(item) {
      return this.selectedId !== null && String(item.id) === String(this.selectedId)
    },
    tagsFor(label) {
      return label ? [...new Set(label.split(',').map(tag => tag.trim()).filter(Boolean))] : []
    },
    taskTime(item, finished) {
      if (finished) return item.finishTime?.slice(5, 16)
      if (item.planEndTime) return '截止 ' + item.planEndTime.slice(5, 16)
      if (item.planStartTime) return '开始 ' + item.planStartTime.slice(5, 16)
      return ''
    },
    submitTodo() {
      if (!this.addButtonLoading && this.toDoForm.content.trim()) this.$emit('add')
    }
  }
}
</script>

<style lang="scss" scoped>
.todo-list-panel {
  display: grid;
  flex: 1;
  min-height: 0;
  grid-template-rows: repeat(2, minmax(0, max-content));
  align-items: start;
  gap: 14px;
}

.todo-list-section {
  display: flex;
  flex-direction: column;
  min-width: 0;
  max-height: 100%;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  background: var(--pnkx-surface);
}

.list-header,
.todo-composer,
:deep(.pagination-container) {
  flex-shrink: 0;
}

.list-header {
  min-height: 58px;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 14px;
}

.list-icon {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--pnkx-primary-soft);
  color: var(--el-color-primary);
  font-size: 17px;

  &.is-finished {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
  }
}

.list-heading {
  margin: 0;
  color: var(--pnkx-text);
  font-size: 16px;
  font-weight: 650;
}

.list-count {
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text-secondary);
  font-size: 12px;
}

.todo-composer {
  margin: 0 12px 8px;
  padding: 8px;
  border: 1px solid var(--pnkx-border);
  border-radius: 8px;
  background: var(--pnkx-surface-muted);

  &:focus-within { border-color: var(--el-color-primary); }
}

.composer-row {
  display: flex;
  align-items: center;
  gap: 6px;

  .el-button { margin-left: 0; }
}

.todo-input {
  flex: 1;
  min-width: 0;
  padding: 5px;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--pnkx-text);
  font: inherit;

  &::placeholder { color: var(--pnkx-text-secondary); }
}

.todo-composer :deep(.composer-date) {
  display: flex;
  --el-date-editor-datetimerange-width: 100%;
  width: 100%;
  margin-top: 8px;
}

.todo-items {
  min-height: 0;
  margin: 0;
  padding: 0 8px 8px;
  list-style: none;
  overflow-y: auto;
  overscroll-behavior-y: contain;
  scrollbar-width: thin;
  scrollbar-color: var(--pnkx-border) transparent;
}

.todo-row {
  display: flex;
  align-items: stretch;
  min-height: 50px;
  border-radius: 7px;

  & + & { border-top: 1px solid var(--pnkx-border-soft); }
  &:hover { background: var(--pnkx-surface-muted); }

  &.is-selected {
    background: var(--pnkx-primary-soft);
    box-shadow: inset 3px 0 var(--el-color-primary);
  }

  &.is-finished .row-title { color: var(--pnkx-text-secondary); }
}

.status-button,
.todo-row-open {
  min-width: 0;
  padding: 0;
  border: 0;
  border-radius: 7px;
  background: transparent;
  cursor: pointer;

  &:focus-visible {
    outline: 2px solid var(--el-color-primary);
    outline-offset: -2px;
  }
}

.status-button {
  flex: 0 0 42px;
  display: grid;
  place-items: center;

  .el-icon { visibility: hidden; }

  &:hover .status-circle {
    border-color: var(--el-color-primary);
    color: var(--el-color-primary);
  }

  &:hover .el-icon,
  &:focus-visible .el-icon { visibility: visible; }

  .is-finished & .status-circle {
    border-color: transparent;
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
  }

  .is-finished & .el-icon { visibility: visible; }
}

.status-circle {
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border: 1px solid var(--pnkx-text-muted);
  border-radius: 50%;
  color: var(--pnkx-text-secondary);
}

.todo-row-open {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 9px 10px 9px 0;
  text-align: left;

  &:first-child { padding-left: 12px; }
}

.row-copy { min-width: 0; }

.row-title {
  display: block;
  color: var(--pnkx-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.row-meta,
.row-time {
  display: flex;
  align-items: center;
  gap: 5px;
  color: var(--pnkx-text-secondary);
  font-size: 12px;
}

.row-meta {
  margin-top: 4px;
  flex-wrap: wrap;
}

.row-time { white-space: nowrap; }

.row-arrow {
  flex-shrink: 0;
  color: var(--pnkx-text-secondary);

  .is-selected & { color: var(--el-color-primary); }
}

.mini-tag {
  max-width: 100%;
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text-secondary);
  font-size: 11px;
  line-height: 1.6;
  overflow-wrap: anywhere;

  &.success { background: var(--pnkx-success-soft); color: var(--pnkx-success); }
  &.warning { background: var(--pnkx-warning-soft); color: var(--pnkx-warning); }
  &.danger { background: var(--pnkx-danger-soft); color: var(--pnkx-danger); }
}

.priority-dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-right: 3px;
  border-radius: 50%;
  background: var(--pnkx-text-muted);

  &.priority-2 { background: var(--pnkx-primary); }
  &.priority-3 { background: var(--pnkx-warning); }
  &.priority-4 { background: var(--pnkx-danger); }
}

.todo-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 96px;
  min-height: 0;
  padding: 12px;
  color: var(--pnkx-text-secondary);
  font-size: 13px;
}

:deep(.pagination-container) {
  height: auto !important;
  margin: 0;
  padding: 8px 12px;
  border-top: 1px solid var(--pnkx-border-soft);

  .el-pagination {
    position: static;
    justify-content: flex-end;
    flex-wrap: wrap;
    row-gap: 5px;
  }
}

@container todo-workspace (min-width: 840px) {
  .todo-list-panel:not(.is-compact) {
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
    grid-template-rows: minmax(0, 1fr);
  }
}

@container todo-workspace (width < 480px) {
  .todo-list-panel { gap: 8px; }

  .list-header {
    min-height: 40px;
    padding: 6px 10px;
  }

  .list-icon {
    width: 26px;
    height: 26px;
  }

  :deep(.pagination-container) {
    padding: 4px 8px !important;

    .el-pagination {
      gap: 4px;
    }

    .el-pagination__sizes,
    .el-pagination__jump {
      order: 1;
      margin: 0;
    }

    .el-pagination__jump .el-pagination__goto,
    .el-pagination__jump .el-pagination__classifier {
      margin-inline: 4px;
    }

    .el-pagination__sizes .el-select__wrapper,
    .el-pagination__jump .el-input__wrapper {
      min-height: 28px;
      height: 28px;
      padding-block: 0;
    }

    .el-pager li,
    .btn-prev,
    .btn-next {
      min-width: 24px;
      height: 26px;
      margin-inline: 2px;
      line-height: 24px;
    }
  }
}
</style>

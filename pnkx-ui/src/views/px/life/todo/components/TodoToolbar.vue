<template>
  <div class="todo-toolbar">
    <div class="todo-scopes" role="group" aria-label="筛选未完成待办">
      <button
        v-for="nav in navList"
        :key="nav.key"
        type="button"
        class="scope-button"
        :aria-pressed="activeNav === nav.key"
        @click="$emit('select-nav', nav.key)"
      >
        <el-icon><component :is="nav.icon" /></el-icon>
        {{ nav.label }}
        <span class="scope-count pnkx-tabular">{{ nav.count }}</span>
      </button>
    </div>
    <div class="todo-filters">
      <el-select
        :model-value="null"
        class="todo-search"
        :remote-method="(query) => $emit('search', query)"
        :loading="searchLoading"
        filterable
        default-first-option
        remote
        placeholder="搜索待办"
        aria-label="搜索并打开待办"
        @change="$emit('open', $event)"
      >
        <template #prefix><el-icon><Search /></el-icon></template>
        <el-option
          v-for="item in options"
          :key="item.id"
          :label="item.content"
          :value="item.id"
        />
      </el-select>
      <el-select
        :model-value="activeTag || null"
        class="todo-tag-filter"
        placeholder="标签筛选"
        aria-label="按标签筛选未完成待办"
        clearable
        filterable
        @change="$emit('select-tag', $event || '')"
      >
        <template #prefix><el-icon><PriceTag /></el-icon></template>
        <el-option
          v-for="tag in labelOptions"
          :key="tag"
          :label="tag"
          :value="tag"
        />
      </el-select>
    </div>
  </div>
</template>

<script>
export default {
  name: 'TodoToolbar',
  emits: ['search', 'open', 'select-nav', 'select-tag'],
  props: {
    options: { type: Array, default: () => [] },
    searchLoading: Boolean,
    navList: { type: Array, default: () => [] },
    activeNav: { type: String, required: true },
    labelOptions: { type: Array, default: () => [] },
    activeTag: { type: String, default: '' }
  }
}
</script>

<style lang="scss" scoped>
.todo-toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 12px 20px;
  padding: 10px 12px;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  background: var(--pnkx-surface);
}

.todo-scopes,
.todo-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.scope-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 34px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--pnkx-text-secondary);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;

  .el-icon { font-size: 16px; }

  &:hover { background: var(--pnkx-surface-muted); }

  &[aria-pressed='true'] {
    background: var(--pnkx-primary-soft);
    color: var(--el-color-primary);
  }

  &:focus-visible { outline: 2px solid var(--el-color-primary); }
}

.scope-count {
  min-width: 18px;
  padding: 1px 4px;
  border-radius: 5px;
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text-secondary);
  font-size: 11px;
  text-align: center;

  [aria-pressed='true'] & {
    background: var(--pnkx-surface);
    color: inherit;
  }
}

.todo-filters {
  flex: 0 1 372px;
  flex-wrap: nowrap;
  gap: 8px;

  .todo-search { flex: 1; min-width: 0; }
  .todo-tag-filter { flex: 0 1 132px; min-width: 104px; }

  :deep(.el-select__wrapper) {
    min-width: 0;
    min-height: 34px;
  }

  :deep(.el-select__placeholder.is-transparent) {
    opacity: 1 !important;
    visibility: visible !important;
  }
}

@container todo-workspace (max-width: 839px) {
  .todo-filters { flex: 1 1 100%; }
}

@container todo-workspace (max-width: 440px) {
  .todo-scopes {
    width: 100%;
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@container todo-workspace (345px <= width <= 440px) {
  .todo-scopes {
    grid-template-columns: repeat(2, minmax(0, 3fr)) repeat(2, minmax(0, 4fr));
  }

  .scope-button {
    gap: 3px;
    padding-inline: 4px;
    font-size: 12px;

    .el-icon { display: none; }
  }
}
</style>

<template>
  <aside class="note-sidebar" aria-label="笔记目录">
    <div class="directory-header">
      <nav class="directory-path" aria-label="当前目录">
        <button
          v-if="params.length > 1"
          type="button"
          class="directory-back"
          title="返回上级"
          aria-label="返回上级"
          @click="$emit('back')"
        >
          <el-icon><ArrowLeft /></el-icon>
        </button>
        <ol>
          <li v-for="(item, index) in params" :key="index">
            <el-icon v-if="index > 0" aria-hidden="true"><ArrowRight /></el-icon>
            <span v-if="index === params.length - 1" aria-current="location">{{ item.breadcrumb }}</span>
            <button v-else type="button" @click="$emit('breadcrumb', index)">{{ item.breadcrumb }}</button>
          </li>
        </ol>
      </nav>
      <el-input
        v-model="searchModel"
        prefix-icon="Search"
        placeholder="搜索笔记..."
        aria-label="搜索笔记"
        @input="$emit('search')"
      >
        <template #suffix>
          <button
            v-if="modelValue"
            type="button"
            class="clear-search"
            aria-label="清空搜索"
            @click="$emit('clear-search')"
          >
            <el-icon><CircleClose /></el-icon>
          </button>
        </template>
      </el-input>
    </div>

    <div
      ref="fileList"
      class="file-list"
      v-loading="listLoading"
      @contextmenu.prevent.stop="$emit('contextmenu', $event, 'empty')"
    >
      <div v-if="listError" class="directory-empty">
        <p>{{ listError }}</p>
        <el-button size="small" @click="$emit('retry-list')">重试</el-button>
      </div>
      <div v-else-if="!list.length && !listLoading" class="directory-empty">
        <el-icon aria-hidden="true"><FolderOpened /></el-icon>
        <p>{{ modelValue.trim() ? '没有匹配的笔记或文件夹' : '这个目录还没有内容' }}</p>
        <el-button v-if="modelValue.trim()" size="small" @click="$emit('clear-search')">清空搜索</el-button>
      </div>

      <section v-for="group in fileGroups" :key="group.type" class="file-group">
        <h2>{{ group.label }} <span>{{ group.items.length }}</span></h2>
        <ul>
          <li
            v-for="item in group.items"
            :key="itemKey(item)"
            class="file-row"
            :class="{ 'is-active': itemKey(item) === activeKey }"
            @contextmenu.prevent.stop="$emit('contextmenu', $event, item)"
          >
            <button
              type="button"
              class="file-entry"
              :data-item-key="itemKey(item)"
              :aria-current="group.type === 'note' && itemKey(item) === activeKey ? 'true' : undefined"
              :draggable="!item.shared"
              @dragstart="$emit('drag', $event, item)"
              @dragover="group.type === 'folder' && !item.shared && $event.preventDefault()"
              @drop="group.type === 'folder' && $emit('drop', $event, item)"
              @click="$emit('open', item)"
            >
              <el-icon class="file-icon" :class="{ 'file-icon--folder': group.type === 'folder' }" aria-hidden="true">
                <Folder v-if="group.type === 'folder'" />
                <Document v-else />
              </el-icon>
              <span class="file-details">
                <span class="file-name" :title="item.name || item.title">{{ item.name || item.title || '无标题笔记' }}</span>
                <span v-if="item.content" class="file-preview">{{ item.content.replace(regex, '') }}</span>
                <time v-if="item.updateTime || item.createTime">{{ item.updateTime || item.createTime }}</time>
              </span>
              <el-icon v-if="item.shared" class="file-marker" role="img" aria-label="共享" :title="item.permission === 'edit' ? '共享 · 可编辑' : '共享 · 只读'"><Share /></el-icon>
              <el-icon v-if="item.password" class="file-marker" role="img" aria-label="需要密码"><Lock /></el-icon>
              <el-icon v-if="group.type === 'folder'" class="folder-chevron" aria-hidden="true"><ArrowRight /></el-icon>
            </button>
            <button
              v-if="!item.shared"
              type="button"
              class="file-actions"
              :aria-label="`${item.name || item.title || '无标题笔记'}的操作`"
              aria-haspopup="menu"
              title="更多操作"
              @click.stop="openActions($event, item)"
            >
              <el-icon><MoreFilled /></el-icon>
            </button>
          </li>
        </ul>
      </section>
    </div>
  </aside>
</template>

<script>
export default {
  name: 'NoteSidebar',
  emits: ['back', 'search', 'clear-search', 'retry-list', 'breadcrumb', 'open', 'contextmenu', 'drag', 'drop', 'update:modelValue'],
  props: {
    modelValue: { type: String, default: '' },
    params: { type: Array, default: () => [] },
    list: { type: Array, default: () => [] },
    listLoading: { type: Boolean, default: false },
    listError: { type: String, default: '' },
    activeKey: { type: String, default: '' },
    regex: { type: RegExp, default: undefined }
  },
  computed: {
    fileGroups() {
      return [
        { type: 'folder', label: '文件夹', items: this.list.filter(item => item.type === 'folder') },
        { type: 'note', label: '笔记', items: this.list.filter(item => item.type === 'note') }
      ].filter(group => group.items.length)
    },
    searchModel: {
      get() { return this.modelValue },
      set(value) { this.$emit('update:modelValue', value) }
    }
  },
  methods: {
    itemKey(item) { return `${item.shared ? 'shared' : 'own'}-${item.type}-${item.id}` },
    getScrollTop() {
      return this.$refs.fileList.scrollTop
    },
    restoreScroll(scrollTop, activeKey) {
      const list = this.$refs.fileList
      list.scrollTop = scrollTop
      list.querySelector(`[data-item-key="${activeKey}"]`)?.focus({ preventScroll: true })
    },
    openActions(event, item) {
      const { right, bottom } = event.currentTarget.getBoundingClientRect()
      this.$emit('contextmenu', { clientX: right, clientY: bottom, trigger: event.currentTarget }, item)
    }
  }
}
</script>

<style lang="scss" scoped>
.note-sidebar {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  margin: 0;
  padding: 0;
  border-radius: 0;
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text);
  line-height: 1.45;
}

.directory-header {
  display: grid;
  gap: 12px;
  padding: 16px;
  border-bottom: 1px solid var(--pnkx-border);
}

.clear-search {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--pnkx-text-muted);
  cursor: pointer;

  &:hover { color: var(--pnkx-primary); }
}

.directory-path {
  display: flex;
  align-items: center;
  min-height: 28px;
  min-width: 0;
  gap: 6px;

  ol {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    min-width: 0;
    gap: 4px;
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    display: flex;
    align-items: center;
    min-width: 0;
    gap: 4px;
    color: var(--pnkx-text-muted);
    font-size: 12px;
  }

  button {
    padding: 4px;
    border: 0;
    border-radius: 6px;
    background: transparent;
    color: var(--pnkx-text-secondary);
    font: inherit;
    cursor: pointer;
    overflow-wrap: anywhere;

    &:hover {
      background: var(--pnkx-primary-soft);
      color: var(--pnkx-primary);
    }
  }

  .directory-back {
    display: grid;
    flex: none;
    place-items: center;
    width: 26px;
    height: 26px;
  }

  [aria-current] {
    padding: 0 4px;
    font-size: 14px;
    font-weight: 650;
    color: var(--pnkx-text);
    overflow-wrap: anywhere;
  }
}

.file-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 14px 10px 20px;
}

.file-group {
  & + & { margin-top: 18px; }

  h2 {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin: 0 6px 7px;
    color: var(--pnkx-text-secondary);
    font-size: 12px;
    font-weight: 600;

    span { font-variant-numeric: tabular-nums; }
  }

  ul {
    display: grid;
    gap: 4px;
    list-style: none;
    margin: 0;
    padding: 0;
  }
}

.file-row {
  display: flex;
  align-items: flex-start;
  min-width: 0;
  border: 1px solid transparent;
  border-radius: var(--pnkx-radius-md);

  &:hover, &:focus-within {
    background: var(--pnkx-surface);
  }

  &.is-active {
    background: var(--pnkx-primary-soft);
    border-color: color-mix(in srgb, var(--pnkx-primary) 24%, transparent);

    .file-name { color: var(--pnkx-primary); }
  }
}

.file-entry, .file-actions {
  background: transparent;
  border: 0;
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.file-entry {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  flex: 1;
  min-width: 0;
  padding: 9px 8px;
  border-radius: var(--pnkx-radius-md);
  text-align: left;
}

.file-icon {
  display: grid;
  flex: none;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--pnkx-surface);
  color: var(--pnkx-primary);
  font-size: 16px;

  &--folder {
    background: var(--pnkx-warning-soft);
    color: var(--pnkx-warning);
  }
}

.file-details {
  display: grid;
  align-self: center;
  gap: 3px;
  flex: 1;
  min-width: 0;
}

.file-name, .file-preview {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-name {
  font-size: 14px;
  font-weight: 600;
}

.file-preview, time {
  font-size: 12px;
  color: var(--pnkx-text-secondary);
  line-height: 1.5;
}

time {
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-actions {
  display: grid;
  flex: none;
  place-items: center;
  width: 28px;
  height: 28px;
  margin: 10px 5px 0 0;
  border-radius: 6px;
  color: var(--pnkx-text-muted);

  &:hover {
    color: var(--pnkx-primary);
    background: var(--pnkx-surface);
  }
}

.file-marker, .folder-chevron {
  flex: none;
  align-self: center;
  color: var(--pnkx-text-muted);
}

.directory-empty {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 28px 8px;
  color: var(--pnkx-text-secondary);
  text-align: center;

  p { margin: 0; }
  .el-icon { font-size: 24px; }
}
</style>

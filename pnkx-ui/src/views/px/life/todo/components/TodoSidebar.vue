<!--
 * @Author: PHY
 * @Description: 待办页左侧边栏（搜索/导航过滤/标签过滤）—— 从 index.vue 拆出
-->
<template>
  <aside class="sidebar">
    <!-- 搜索栏 -->
    <div class="search-wrapper">
      <div class="back-btn" @click="$emit('back')">
        <svg-icon icon-class="back" />
      </div>
      <div class="search-box">
        <svg-icon icon-class="搜索" class="search-icon" />
        <el-select
          v-model="searchModel"
          class="search-select"
          :remote-method="(q) => $emit('search', q)"
          clearable
          :loading="searchLoading"
          filterable
          default-first-option
          remote
          placeholder="搜索待办..."
          @change="(v) => $emit('change', v)"
        >
          <el-option
            v-for="item in options"
            :key="item.id"
            :label="item.content"
            :value="item.id"
          />
        </el-select>
      </div>
    </div>

    <!-- 导航过滤 -->
    <div class="nav-list">
      <div
        v-for="nav in navList"
        :key="nav.key"
        class="nav-card"
        :class="{ active: activeNav === nav.key }"
        @click="$emit('select-nav', nav.key)"
      >
        <div class="nav-icon-wrapper" :class="'nav-tone--' + (nav.tone || 'primary')">
          <svg-icon :icon-class="nav.icon" class="nav-icon" />
        </div>
        <div class="nav-info">
          <span class="nav-label">{{ nav.label }}</span>
          <span class="nav-count">{{ nav.count }}</span>
        </div>
      </div>
    </div>

    <!-- 标签过滤 -->
    <div class="tag-section">
      <div class="section-title">标签</div>
      <div class="tag-cloud">
        <span
          v-for="(tag, index) in labelOptions"
          :key="tag"
          class="tag-item"
          :class="[
            tagTypes[index % tagTypes.length],
            { active: activeTag === tag }
          ]"
          @click="$emit('select-tag', tag)"
        >
          {{ tag }}
        </span>
      </div>
    </div>
  </aside>
</template>

<script>
export default {
  name: 'TodoSidebar',
  emits: ['back', 'search', 'change', 'select-nav', 'select-tag', 'update:modelValue'],
  props: {
    // 搜索关键字（v-model）
    modelValue: { type: [String, Number], default: '' },
    // 远程搜索结果
    options: { type: Array, default: () => [] },
    searchLoading: { type: Boolean, default: false },
    navList: { type: Array, default: () => [] },
    activeNav: { type: String, default: '1' },
    labelOptions: { type: Array, default: () => [] },
    activeTag: { type: String, default: '' },
    tagTypes: { type: Array, default: () => [] }
  },
  computed: {
    searchModel: {
      get() {
        return this.modelValue
      },
      set(value) {
        this.$emit('update:modelValue', value)
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.sidebar {
  width: 320px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  border-right: 1px solid var(--border-primary);
  display: flex;
  flex-direction: column;
  box-shadow: var(--shadow-sm);
  position: relative;
  z-index: 10;
  overflow-y: auto;

  &::-webkit-scrollbar {
    width: 6px;
  }

  &::-webkit-scrollbar-track {
    background: transparent;
  }

  &::-webkit-scrollbar-thumb {
    background: var(--border-primary);
    border-radius: 3px;

    &:hover {
      background: var(--text-tertiary);
    }
  }
}

// 搜索栏
.search-wrapper {
  padding: var(--space-5);
  display: flex;
  gap: var(--space-3);
  align-items: center;
  border-bottom: 1px solid var(--border-primary);

  .back-btn {
    width: 40px;
    height: 40px;
    display: flex;
    align-items: center;
    justify-content: center;
    border-radius: var(--radius-sm);
    background: var(--bg-card);
    cursor: pointer;
    transition: all var(--duration-normal) var(--ease-default);
    box-shadow: var(--shadow-sm);

    &:hover {
      background: var(--color-primary);
      color: white;
      transform: translateX(-2px);
    }

    .svg-icon {
      font-size: 18px;
    }
  }

  .search-box {
    flex: 1;
    position: relative;

    .search-icon {
      position: absolute;
      left: 14px;
      top: 50%;
      transform: translateY(-50%);
      font-size: var(--text-base);
      color: var(--text-tertiary);
      pointer-events: none;
      z-index: 1;
    }

    .search-select {
      width: 100%;

      ::v-deep .el-input__inner {
        height: 40px;
        padding: 0 var(--space-4) 0 42px;
        border: none;
        border-radius: var(--radius-md);
        background: var(--bg-card);
        font-size: var(--text-sm);
        color: var(--text-primary);
        box-shadow: var(--shadow-sm);

        &::placeholder {
          color: var(--text-tertiary);
        }

        &:focus {
          outline: none;
          box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.12), var(--shadow-md);
        }
      }
    }
  }
}

// 导航列表
.nav-list {
  padding: var(--space-4);
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  border-bottom: 1px solid var(--border-primary);
}

.nav-card {
  display: flex;
  align-items: center;
  padding: 14px var(--space-4);
  background: var(--bg-card);
  border-radius: var(--radius-md);
  cursor: pointer;
  transition: all var(--duration-normal) var(--ease-default);
  box-shadow: var(--shadow-sm);
  border-left: 3px solid transparent;

  &:hover {
    transform: translateX(4px);
    box-shadow: var(--shadow-md);
    background: var(--bg-hover);
  }

  &.active {
    background: var(--bg-hover);
    border-left-color: var(--color-primary);
  }

  .nav-icon-wrapper {
    width: 34px;
    height: 34px;
    display: flex;
    align-items: center;
    justify-content: center;
    border-radius: 8px;
    margin-right: 12px;
    background: var(--pnkx-primary-soft);
    color: var(--pnkx-primary);

    &.nav-tone--warning {
      background: var(--pnkx-warning-soft);
      color: var(--pnkx-warning);
    }

    &.nav-tone--success {
      background: var(--pnkx-success-soft);
      color: var(--pnkx-success);
    }

    &.nav-tone--info {
      background: var(--pnkx-surface-muted);
      color: var(--pnkx-text-secondary);
    }

    .nav-icon {
      font-size: 16px;
      color: currentColor;
    }
  }

  .nav-info {
    flex: 1;
    display: flex;
    align-items: center;
    justify-content: space-between;

    .nav-label {
      font-size: var(--text-sm);
      font-weight: var(--font-semibold);
      color: var(--text-primary);
    }

    .nav-count {
      font-size: var(--text-sm);
      color: var(--text-secondary);
      background: var(--bg-hover);
      padding: 2px 10px;
      border-radius: 12px;
      min-width: 28px;
      text-align: center;
    }
  }
}

// 标签区域
.tag-section {
  padding: var(--space-5) var(--space-4);

  .section-title {
    font-size: var(--text-xs);
    font-weight: var(--font-semibold);
    color: var(--text-secondary);
    text-transform: uppercase;
    letter-spacing: 1px;
    margin-bottom: 14px;
  }

  .tag-cloud {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }
}

.tag-item {
  display: inline-block;
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all var(--duration-normal) var(--ease-default);
  border: 1px solid var(--pnkx-border);
  background: var(--pnkx-surface-muted);
  color: var(--pnkx-text-secondary);

  &:hover {
    border-color: var(--pnkx-primary);
    color: var(--pnkx-primary);
  }

  &.success {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
    border-color: transparent;
  }

  &.warning {
    background: var(--pnkx-warning-soft);
    color: var(--pnkx-warning);
    border-color: transparent;
  }

  &.danger {
    background: var(--pnkx-danger-soft);
    color: var(--pnkx-danger);
    border-color: transparent;
  }

  &.info {
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text-secondary);
    border-color: var(--pnkx-border);
  }

  &.active {
    background: var(--pnkx-primary);
    color: var(--pnkx-text-inverse);
    border-color: var(--pnkx-primary);
  }
}

@media (max-width: 991.98px) {
  .sidebar {
    width: 100%;
    border-right: none;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    margin-bottom: 4px;
    overflow: visible;
  }

  .search-wrapper {
    padding: 12px;
  }

  .nav-list {
    padding: 10px 12px;
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 8px;
  }

  .nav-card {
    padding: 8px 10px;
    border-left: none;
    border: 1px solid var(--pnkx-border);

    &:hover {
      transform: none;
    }

    &.active {
      border-color: var(--pnkx-primary);
      background: var(--pnkx-primary-soft);
    }

    .nav-icon-wrapper {
      display: none;
    }
  }

  .tag-section {
    padding: 10px 12px 12px;

    .section-title {
      margin-bottom: 8px;
    }
  }
}
</style>

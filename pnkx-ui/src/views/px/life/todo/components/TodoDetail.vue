<!-- eslint-disable vue/no-mutating-props -->
<!--
 * @Author: PHY
 * @Description: 待办详情编辑面板（内容/属性/标签/备注/保存）—— 从 index.vue 拆出
 * 说明：toDoDetails 按引用共享，字段就地编辑；保存/删除等业务动作由父组件处理
-->
<template>
  <div class="detail-panel"><assignment-history v-if="!readOnly && toDoDetails.id" type="todo" :source-id="toDoDetails.id" :key="toDoDetails.id" @changed="toDoDetails.performer=String($event).split(',').map(Number)" />
    <!-- 详情头部 -->
    <div class="detail-header">
      <button type="button" class="detail-back" @click="$emit('close')">
        <svg-icon icon-class="back" />
        <span>{{ backLabel }}</span>
      </button>
      <div v-if="!readOnly" class="detail-actions">
        <el-button
          size="small"
          type="primary"
          @click="$emit('save')"
        >
          保存
        </el-button>
        <el-button
          size="small"
          :disabled="!toDoDetails.planEndTime"
          @click="$emit('open-reminder')"
        >
          设置提醒
        </el-button>
        <el-button
          size="small"
          type="danger"
          @click="$emit('delete')"
        >
          删除
        </el-button>
      </div>
    </div>

    <div v-if="readOnly" class="detail-content-input">
      <h2>{{ toDoDetails.content }}</h2>
      <p>{{ toDoDetails.status ? '已完成' : '未完成' }}</p>
      <p v-if="toDoDetails.planEndTime">到期 {{ toDoDetails.planEndTime }}</p>
      <p v-if="toDoDetails.label?.length">{{ toDoDetails.label.join('、') }}</p>
      <div v-if="toDoDetails.remark" class="markdown-body" v-html="sanitizeHtml(toDoDetails.remark)"></div>
    </div>
    <template v-else>
    <!-- 内容输入 -->
    <div class="detail-content-input">
      <input
        v-model="toDoDetails.content"
        placeholder="待办内容..."
        class="detail-title-input"
      />
    </div>

    <!-- 属性区域 -->
    <div class="detail-props">
      <!-- 状态 -->
      <div class="prop-row">
        <div class="prop-label">
          <svg-icon icon-class="正确" class="prop-icon" />
          <span>状态</span>
        </div>
        <el-switch
          v-model="toDoDetails.status"
          active-text="已完成"
          inactive-text="未完成"
        />
      </div>

      <!-- 标签 -->
      <div class="prop-row">
        <div class="prop-label">
          <svg-icon icon-class="验证码" class="prop-icon" />
          <span>标签</span>
        </div>
        <div class="prop-content">
          <span
            v-for="(tag, index) in toDoDetails.label"
            :key="tag"
            class="detail-tag"
            :class="tagTypes[index % tagTypes.length]"
          >
            {{ tag }}{{ tag === '采购' ? ' · 固定' : '' }}
            <el-icon class="tag-close" @click="handleDeleteLabel(tag)"><Close /></el-icon>
          </span>
          <el-select
            v-model="newLabel"
            @change="handleChangeLabel"
            filterable
            allow-create
            placeholder="添加标签"
            size="small"
            class="tag-select"
          >
            <el-option
              v-for="item in [...new Set(['采购', ...labelOptions])]"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </div>
      </div>

      <!-- 执行者 -->
      <div class="prop-row">
        <div class="prop-label">
          <svg-icon icon-class="用户" class="prop-icon" />
          <span>执行者</span>
        </div>
        <div class="prop-content">
          <el-select
            v-model="toDoDetails.performer"
            :disabled="!!toDoDetails.id"
            multiple
            placeholder="请选择执行者"
            size="small"
            class="full-select"
          >
            <el-option
              v-for="item in userList"
              :key="item.userId"
              :label="item.nickName"
              :value="item.userId"
            />
          </el-select>
        </div>
      </div>

      <!-- 时间 -->
      <div class="prop-row">
        <div class="prop-label">
          <svg-icon icon-class="时间" class="prop-icon" />
          <span>计划时间</span>
        </div>
        <div class="prop-content">
          <el-date-picker
            v-model="timeModel"
            type="datetimerange"
            :picker-options="pickerOptions"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            align="right"
            size="small"
            class="full-select"
          />
        </div>
      </div>
    </div>

    <todo-shopping v-if="toDoDetails.id && (toDoDetails.label || []).includes('采购')" :todo-id="toDoDetails.id" :completed="!!toDoDetails.status" @completed="toDoDetails.status=true; toDoDetails.kanbanStatus=2" />

    <!-- 备注 -->
    <div class="detail-editor">
      <editor
        ref="editor"
        :height="300"
        v-model="toDoDetails.remark"
      />
    </div>

    <!-- 浮动保存按钮 -->
    <div class="fab-save" @click="$emit('save')" title="保存">
      <svg-icon icon-class="保存" />
    </div>
    </template>
  </div>
</template>

<script>
/* eslint-disable vue/no-mutating-props */
import TodoShopping from '@/components/TodoShopping.vue'
import Editor from '@/components/Editor'
import { sanitizeHtml } from '@/utils/sanitizeHtml'

export default {
  name: 'TodoDetail',
  components: { Editor, TodoShopping },
  emits: ['close', 'save', 'delete', 'open-reminder', 'update:time'],
  props: {
    // 待办详情对象（按引用共享，字段就地编辑；保存动作由父组件触发）
    toDoDetails: { type: Object, required: true },
    // 计划时间区间 [start, end]（v-model:time）
    time: { type: Array, default: () => [] },
    labelOptions: { type: Array, default: () => [] },
    userList: { type: Array, default: () => [] },
    tagTypes: { type: Array, default: () => [] },
    pickerOptions: { type: Object, default: () => ({}) },
    readOnly: Boolean,
    backLabel: { type: String, default: '返回列表' }
  },
  data() {
    return {
      // 新增标签
      newLabel: ''
    }
  },
  watch: {
    // 切换到另一条待办时重置标签输入
    'toDoDetails.id'() {
      this.newLabel = ''
    }
  },
  computed: {
    timeModel: {
      get() {
        return this.time
      },
      set(value) {
        this.$emit('update:time', value)
      }
    }
  },
  methods: {
    sanitizeHtml,
    /**
     * 新加待办标签
     */
    handleChangeLabel(value) {
      if (!this.toDoDetails.label) this.toDoDetails.label = []
      if (!this.toDoDetails.label.includes(value)) this.toDoDetails.label.push(value)
      this.newLabel = ''
    },
    /**
     * 删除待办标签
     */
    handleDeleteLabel(tag) {
      this.toDoDetails.label.splice(this.toDoDetails.label.indexOf(tag), 1)
    }
  }
}
</script>

<style lang="scss" scoped>
.detail-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  background: var(--bg-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  overflow: hidden;
}

.detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--space-4) 24px;
  border-bottom: 1px solid var(--border-primary);
  background: var(--bg-card);

  .detail-back {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    font-size: var(--text-sm);
    color: var(--text-secondary);
    cursor: pointer;
    padding: 6px 12px;
    border-radius: var(--radius-sm);
    border: 0;
    background: transparent;
    transition: all var(--duration-normal) var(--ease-default);

    &:hover {
      background: var(--bg-hover);
      color: var(--color-primary);
    }
    &:focus-visible { outline: 2px solid var(--pnkx-primary); }
  }
}

.detail-content-input {
  padding: var(--space-5) 24px 8px;

  .detail-title-input {
    width: 100%;
    font-size: var(--text-xl);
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
}

// 属性区域
.detail-props {
  padding: var(--space-4) 24px;

  .prop-row {
    display: flex;
    align-items: center;
    padding: var(--space-3) 0;
    border-bottom: 1px solid var(--border-primary);

    &:last-child {
      border-bottom: none;
    }

    .prop-label {
      width: 100px;
      display: flex;
      align-items: center;
      gap: var(--space-2);
      font-size: var(--text-sm);
      font-weight: var(--font-semibold);
      color: var(--text-secondary);
      flex-shrink: 0;

      .prop-icon {
        font-size: var(--text-base);
      }
    }

    .prop-content {
      flex: 1;
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--space-2);

      .detail-tag {
        display: inline-flex;
        align-items: center;
        gap: var(--space-1);
        padding: 4px 10px;
        border-radius: 6px;
        font-size: var(--text-xs);
        font-weight: 600;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);

        &.success {
          background: var(--pnkx-success-soft);
          color: var(--pnkx-success);
        }

        &.warning {
          background: var(--pnkx-warning-soft);
          color: var(--pnkx-warning);
        }

        &.danger {
          background: var(--pnkx-danger-soft);
          color: var(--pnkx-danger);
        }

        &.info {
          background: var(--pnkx-surface-muted);
          color: var(--pnkx-text-secondary);
        }

        .tag-close {
          cursor: pointer;
          font-size: var(--text-xs);
          margin-left: 2px;

          &:hover {
            color: var(--pnkx-danger);
          }
        }
      }

      .tag-select {
        width: 140px;
      }

      .full-select {
        width: 100%;
      }
    }
  }
}

// 编辑器
.detail-editor {
  flex: 1;
  padding: 0 24px 24px;
  min-height: 300px;
}

// 浮动保存按钮
.fab-save {
  position: fixed;
  right: 32px;
  bottom: 32px;
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: var(--pnkx-primary);
  color: var(--pnkx-text-inverse);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: var(--pnkx-shadow-2);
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

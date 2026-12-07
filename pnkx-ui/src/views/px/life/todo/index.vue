<!--
 * @File: index
 * @Author: PHY
 * @Date: 2021/12/30 17:43
 * @Description: 待办事项 - Modern UI/UX Refactored
-->
<template>
  <div class="todo-page">
    <el-tabs v-model="activeTab" class="todo-tabs">
      <el-tab-pane label="待办列表" name="list">
        <div class="todo-container" :class="{ 'todo-container--detail': detailVisible }">
    <!-- 左侧导航面板 -->
    <todo-sidebar
      v-model="toDoSearch"
      :nav-list="navList"
      :active-nav="activeNav"
      :label-options="labelOptions"
      :active-tag="activeTag"
      :tag-types="tagTypes"
      :options="options"
      :search-loading="searchLoading"
      @back="handleBack"
      @search="handleSearch"
      @change="handleChange"
      @select-nav="selectNav"
      @select-tag="handleSearchByLabel"
    />

    <!-- 右侧主内容 -->
    <main ref="mainContent" class="main-area" v-loading="loading">
      <div ref="scrollArea" class="main-content">
        <el-alert
          v-if="listError"
          :type="listForbidden ? 'warning' : 'error'"
          :closable="false"
          show-icon
          class="pnkx-state-banner"
        >
          <template #title>
            {{ listError }}
            <el-button v-if="!listForbidden" link type="primary" :disabled="loading" @click="retryLoad">重试</el-button>
          </template>
        </el-alert>

        <!-- 未选中详情时显示列表 -->
        <template v-if="!detailVisible">
          <div v-if="listForbidden && noFinishList.length === 0 && finishList.length === 0" class="pnkx-state-panel pnkx-state-panel--warning">
            <h2 class="pnkx-state-panel__title">当前账号无待办列表查看权限</h2>
            <p class="pnkx-state-panel__desc">您可返回工作台查看其他已授权模块。</p>
            <div class="pnkx-state-panel__actions">
              <el-button type="primary" @click="$router.push('/index')">返回工作台</el-button>
            </div>
          </div>
          <todo-list-panel
            v-else
            :to-do-form="toDoForm"
            :finish-params="finishParams"
            :no-finish-list="noFinishList"
            :finish-list="finishList"
            :total="total"
            :tag-types="tagTypes"
            :picker-options="pickerOptions"
            :add-button-loading="addButtonLoading"
            :can-add="canAddTodo"
            :can-edit="canEditTodo"
            :has-active-filter="hasActiveFilter"
            @add="addDo"
            @open="openToDoDetails"
            @contextmenu="handleRightClick"
            @change-status="changeStatus"
            @refresh-finish="getFinishToDoList"
            @clear-filter="handleBack"
          />
        </template>

        <!-- 详情编辑区 -->
        <template v-else>
          <div v-if="detailError" class="pnkx-state-panel" :class="detailForbidden ? 'pnkx-state-panel--warning' : 'pnkx-state-panel--error'">
            <h2 class="pnkx-state-panel__title">{{ detailError }}</h2>
            <p class="pnkx-state-panel__desc">
              {{ detailForbidden ? '当前账号没有权限查看或修改这条待办。' : '返回原列表可保留当前筛选与滚动位置，或原地重试。' }}
            </p>
            <div class="pnkx-state-panel__actions">
              <el-button v-if="!detailForbidden && lastDetailId" type="primary" @click="openToDoDetails({ id: lastDetailId })">重试</el-button>
              <el-button @click="closeDetail">{{ fromWorkbench ? '返回工作台' : '返回列表' }}</el-button>
            </div>
          </div>
          <todo-detail
            v-else
            :to-do-details="toDoDetails"
            v-model:time="toDoDetailsTime"
            :label-options="labelOptions"
            :user-list="userList"
            :tag-types="tagTypes"
            :picker-options="pickerOptions"
            :read-only="!canEditCurrentTodo"
            :back-label="fromWorkbench ? '返回工作台' : '返回列表'"
            @close="closeDetail"
            @save="saveToDo"
            @delete="handleDelete(toDoDetails)"
            @open-reminder="$refs.todoReminder.open()"
          />
        </template>
      </div>
    </main>

    <!-- 右键菜单 -->
    <transition name="context-menu">
      <div
        v-if="rightFlag"
        class="context-menu"
        :style="rightStyle"
        v-clickOutSide="handleCloseRightClick"
      >
        <div
          v-for="item in rightFunctions"
          :key="item.id"
          class="menu-item"
          @click="handleRightAction(item)"
        >
          <svg-icon :icon-class="item.icon" class="menu-icon" />
          <span>{{ item.name }}</span>
        </div>
      </div>
    </transition>
    <ReminderSetting
      v-if="toDoDetails.id"
      ref="todoReminder"
      source-type="todo"
      :source-id="toDoDetails.id"
      :source-name="toDoDetails.content"
      :event-time="toDoDetails.planEndTime"
    />
        </div>
      </el-tab-pane>
      <el-tab-pane label="看板视图" name="kanban">
        <todo-kanban v-if="activeTab === 'kanban'" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script>
import { listUser } from '@/api/system/user'
import { addDo, delDo, getDo, listDo, updateDo, getLabelList } from '@/api/px/life/todo'
import TodoKanban from './kanban.vue'
import TodoSidebar from './components/TodoSidebar.vue'
import TodoDetail from './components/TodoDetail.vue'
import TodoListPanel from './components/TodoListPanel.vue'
import ReminderSetting from '@/components/ReminderSetting'
import { isForbidden } from '@/utils/request'
import { hasWorkbenchPermission, isWorkbenchReturn, markWorkbenchChanged } from '@/views/homepage/workbench/routes'

export default {
  name: 'index',
  components: { TodoKanban, TodoSidebar, TodoDetail, TodoListPanel, ReminderSetting },
  data() {
    return {
      // 当前激活的 tab
      activeTab: 'list',
      // 新增按钮loading
      addButtonLoading: false,
      // 主区域loading
      loading: false,
      listError: '',
      listForbidden: false,
      detailError: '',
      detailForbidden: false,
      lastDetailId: null,
      listSnapshot: null,
      // 详情面板可见
      detailVisible: false,
      linkedTodoId: null,
      detailRequest: 0,
      // 待办详情
      toDoDetails: {},
      // 待办详情时间
      toDoDetailsTime: [],
      // 导航数字
      navNumber: {
        all: 0,
        today: 0,
        charge: 0,
        started: 0
      },
      // 当前激活导航
      activeNav: '1',
      // 当前激活标签
      activeTag: '',
      // 导航列表配置（Direction C 语义软底色）
      navList: [
        { key: '1', label: '全部', icon: '编辑02', tone: 'primary', count: 0 },
        { key: '2', label: '今天', icon: '时间', tone: 'warning', count: 0 },
        { key: '3', label: '我负责的', icon: '用户', tone: 'info', count: 0 },
        { key: '4', label: '我发起的', icon: '编辑', tone: 'success', count: 0 }
      ],
      // 标签颜色
      tagTypes: ['', 'success', 'warning', 'danger', 'info'],
      // 未完成待办列表
      noFinishList: [],
      // 已完成待办列表
      finishList: [],
      // 已完成待办数量
      total: 0,
      // 选择时间标志
      selectTime: false,
      // 待办内容
      toDoForm: {
        content: '',
        time: ''
      },
      // 待办搜索关键字
      toDoSearch: '',
      // 搜索加载标志
      searchLoading: false,
      // 待办事项选择项
      options: [],
      // 用户列表
      userList: [],
      // 时间选择快捷选项
      pickerOptions: {
        shortcuts: [
          {
            text: ' 一天',
            onClick(picker) {
              const end = new Date()
              const start = new Date()
              end.setTime(end.getTime() + 3600 * 1000 * 24)
              picker.$emit('pick', [start, end])
            }
          },
          {
            text: ' 一周',
            onClick(picker) {
              const end = new Date()
              const start = new Date()
              end.setTime(end.getTime() + 3600 * 1000 * 24 * 7)
              picker.$emit('pick', [start, end])
            }
          },
          {
            text: ' 一个月',
            onClick(picker) {
              const end = new Date()
              const start = new Date()
              end.setTime(end.getTime() + 3600 * 1000 * 24 * 30)
              picker.$emit('pick', [start, end])
            }
          }
        ]
      },
      // 获取待办列表参数
      noFinishParams: {
        status: '0'
      },
      finishParams: {
        status: '1',
        pageNum: 1,
        pageSize: 10
      },
      // 待选择标签
      labelOptions: [],
      // 右键菜单标志
      rightFlag: false,
      // 右键菜单样式
      rightStyle: '',
      // 右键功能
      rightFunctions: [],
      // 右键选中对象
      rightObject: {}
    }
  },
  computed: {
    fromWorkbench() {
      return this.$route.path !== '/index' && isWorkbenchReturn(this.$store.getters.id)
    },
    canAddTodo() {
      return hasWorkbenchPermission(this.$store.getters.permissions, 'px:life:todo:add')
    },
    canEditTodo() {
      return hasWorkbenchPermission(this.$store.getters.permissions, 'px:life:todo:edit')
    },
    canEditLinkedTodo() {
      return !this.linkedTodoId || this.canEditTodo
    },
    canEditCurrentTodo() {
      return this.canEditTodo && this.canEditLinkedTodo
    },
    hasActiveFilter() {
      return this.activeNav !== '1' || Boolean(this.activeTag) || Boolean(this.toDoSearch)
    }
  },
  mounted() {
    this.openLinkedTodo()
    this.listUser()
    this.getLabelList()
    this.listDo()
    this.getFinishToDoList()
  },
  activated() {
    this.openLinkedTodo()
  },
  beforeRouteUpdate(to) {
    this.openLinkedTodo(to)
  },
  methods: {
    /**
     * 返回
     */
    handleBack() {
      this.detailVisible = false
      this.activeTag = ''
      this.activeNav = '1'
      this.noFinishParams = { status: '0' }
      this.listDo()
    },
    /**
     * 关闭详情并恢复列表筛选、分页、滚动位置与焦点
     */
    closeDetail() {
      this.detailRequest++
      this.detailError = ''
      this.detailForbidden = false
      if (this.linkedTodoId) {
        this.linkedTodoId = null
        if (this.fromWorkbench) {
          this.$router.back()
          this.detailVisible = false
          return
        } else {
          const query = { ...this.$route.query }
          delete query.id
          this.$router.replace({ path: this.$route.path, query })
        }
      }
      this.detailVisible = false
      const snap = this.listSnapshot
      if (snap) {
        this.listSnapshot = null
        this.$nextTick(() => {
          if (this.$refs.scrollArea) {
            this.$refs.scrollArea.scrollTop = snap.scrollTop
          }
          const target = this.$el?.querySelector(`[data-todo-id="${snap.todoId}"]`)
            || this.$el?.querySelector('.todo-list-heading')
          if (target && typeof target.focus === 'function') {
            target.focus({ preventScroll: true })
          }
        })
      }
    },
    retryLoad() {
      this.listDo()
      this.getFinishToDoList()
    },
    openLinkedTodo(route = this.$route) {
      const id = route.query.id || route.params.id
      if (id && String(id) !== String(this.linkedTodoId)) {
        this.linkedTodoId = id
        this.openToDoDetails({ id })
      } else if (!id && this.linkedTodoId) {
        this.detailRequest++
        this.detailVisible = false
      }
      this.linkedTodoId = id
      if (route.query.create === '1' && hasWorkbenchPermission(this.$store.getters.permissions, 'px:life:todo:add')) {
        this.detailVisible = false
        this.$nextTick(() => this.$el.querySelector('.todo-input')?.focus())
      }
    },
    /**
     * 获取待办标签
     */
    getLabelList() {
      getLabelList().then(res => {
        this.labelOptions = res.data
      })
    },
    /**
     * 选择待办
     */
    handleChange(value) {
      if (!value) return
      this.openToDoDetails({ id: value })
    },
    /**
     * 根据label搜索待办
     */
    handleSearchByLabel(value) {
      if (this.activeTag === value) {
        this.activeTag = ''
        this.noFinishParams = { status: '0' }
      } else {
        this.activeTag = value
        this.toDoSearch = value
        this.noFinishParams = { status: '0', label: value }
      }
      this.listDo()
    },
    /**
     * 搜索待办
     */
    handleSearch(value) {
      this.searchLoading = true
      listDo({ searchValue: value }).then(res => {
        this.searchLoading = false
        this.options = res.rows
      })
    },
    /**
     * 删除待办
     */
    handleDelete(todo) {
      this.$confirm('确认删除该待办？', '删除提示', {
        type: 'warning'
      }).then(() => {
        delDo(todo.id).then(() => {
          this.$notify.success('删除成功')
          markWorkbenchChanged('pending')
          this.closeDetail()
          this.listDo()
          this.getFinishToDoList()
        })
      }).catch(() => {})
    },
    /**
     * 选择菜单
     */
    selectNav(index) {
      this.activeNav = index
      this.activeTag = ''
      if (index === '1') {
        this.noFinishParams = { status: '0' }
      } else if (index === '2') {
        this.noFinishParams = {
          status: '0',
          planStartTime: this.getNow().slice(0, 10) + ' 00:00:00',
          planEndTime: this.getNow().slice(0, 10) + ' 23:59:59'
        }
      } else if (index === '3') {
        this.noFinishParams = {
          status: '0',
          performer: this.$store.state.user.id
        }
      } else if (index === '4') {
        this.noFinishParams = {
          status: '0',
          createBy: this.$store.state.user.id
        }
      }
      this.loading = true
      listDo(this.noFinishParams).then(res => {
        this.noFinishList = res.rows || []
        this.listError = ''
        this.listForbidden = false
      }).catch(error => {
        this.listForbidden = isForbidden(error)
        this.listError = this.listForbidden ? '当前账号无权查看待办列表' : '待办列表刷新失败，已保留原筛选与数据'
      }).finally(() => {
        this.loading = false
      })
    },
    /**
     * 保存待办
     */
    saveToDo() {
      if (!this.canEditLinkedTodo) return
      this.toDoDetails.performer = this.toDoDetails.performer.join(',')
      this.toDoDetails.planStartTime = this.parseTime(this.toDoDetailsTime[0])
      this.toDoDetails.planEndTime = this.parseTime(this.toDoDetailsTime[1])
      if (this.toDoDetails.status) {
        this.toDoDetails.finishTime = this.getNow()
        this.toDoDetails.finishBy = this.$store.state.user.id
      }
      if (Array.isArray(this.toDoDetails.label)) {
        this.toDoDetails.label = this.toDoDetails.label.join(',')
      }
      updateDo(this.toDoDetails).then(res => {
        if (res.code === 200) {
          this.listDo()
          this.getFinishToDoList()
          this.$notify.success('保存成功')
          markWorkbenchChanged('pending')
          this.closeDetail()
          this.getLabelList()
        }
      })
    },
    /**
     * 打开待办详情（进入前记录滚动与触发行）
     */
    openToDoDetails(toDo) {
      if (!this.detailVisible) {
        this.listSnapshot = {
          todoId: toDo.id,
          scrollTop: this.$refs.scrollArea ? this.$refs.scrollArea.scrollTop : 0
        }
      }
      this.toDoFlag = false
      this.lastDetailId = toDo.id
      this.detailError = ''
      this.detailForbidden = false
      const request = ++this.detailRequest
      this.loading = true
      getDo(toDo.id).then(res => {
        if (request !== this.detailRequest) return
        if (!res.data) {
          this.detailError = '这条待办已不存在'
          this.detailVisible = true
          return
        }
        this.toDoDetails = res.data
        this.toDoDetails.performer = this.toDoDetails.performer
          ? String(this.toDoDetails.performer).split(',').map(item => Number(item))
          : []
        this.toDoDetailsTime = [
          this.toDoDetails.planStartTime ? new Date(this.toDoDetails.planStartTime) : '',
          this.toDoDetails.planEndTime ? new Date(this.toDoDetails.planEndTime) : ''
        ]
        this.toDoDetails.label = this.toDoDetails.label
          ? String(this.toDoDetails.label).split(',')
          : []
        this.detailVisible = true
        this.$nextTick(() => this.$el.querySelector('.detail-back')?.focus())
      }).catch(error => {
        if (request !== this.detailRequest) return
        this.detailForbidden = isForbidden(error)
        this.detailError = this.detailForbidden ? '当前账号只能查看授权待办' : '待办详情暂时无法读取'
        this.detailVisible = true
      }).finally(() => {
        if (request === this.detailRequest) this.loading = false
      })
    },
    /**
     * 新建待办
     */
    addDo() {
      this.addButtonLoading = true
      const params = {
        content: this.toDoForm.content,
        planStartTime: this.toDoForm.time ? this.parseTime(this.toDoForm.time[0]) : '',
        planEndTime: this.toDoForm.time ? this.parseTime(this.toDoForm.time[1]) : ''
      }
      addDo(params).then(res => {
        if (res.code === 200) {
          this.$notify.success('新增成功')
          markWorkbenchChanged('pending')
          this.addButtonLoading = false
          this.listDo()
          this.getFinishToDoList()
          this.toDoForm = {
            content: '',
            time: ''
          }
          this.selectTime = false
        }
      })
    },
    /**
     * 获取人员列表
     */
    listUser() {
      listUser().then(res => {
        this.userList = res.rows
      })
    },
    /**
     * 获取完成待办列表
     */
    getFinishToDoList() {
      listDo(this.finishParams).then(res => {
        this.finishList = res.rows || []
        this.total = res.total || 0
      }).catch(() => {})
    },
    /**
     * 获取未完成待办列表
     */
    listDo() {
      this.loading = true
      this.navNumber = {
        all: 0,
        today: 0,
        charge: 0,
        started: 0
      }
      listDo(this.noFinishParams).then(res => {
        const rows = res.rows || []
        this.noFinishList = rows
        this.listError = ''
        this.listForbidden = false
        rows.forEach(item => {
          if (!item.status) {
            this.navNumber.all++
            if (item.planStartTime && item.planEndTime && item.planStartTime < this.getNow() && item.planEndTime > this.getNow()) {
              this.navNumber.today++
            }
            if (item.performer && String(item.performer).split(',').indexOf(this.$store.state.user.id + '') !== -1) {
              this.navNumber.charge++
            }
            if (item.createBy && item.createBy === this.$store.state.user.id + '') {
              this.navNumber.started++
            }
          }
        })
        // 更新导航计数
        this.navList[0].count = this.navNumber.all
        this.navList[1].count = this.navNumber.today
        this.navList[2].count = this.navNumber.charge
        this.navList[3].count = this.navNumber.started
      }).catch(error => {
        this.listForbidden = isForbidden(error)
        this.listError = this.listForbidden ? '当前账号无权查看待办列表' : '待办列表暂时无法刷新'
      }).finally(() => {
        this.loading = false
      })
    },
    /**
     * 改变状态
     */
    changeStatus(item) {
      const params = {
        id: item.id,
        status: !item.status
      }
      if (!item.status) {
        params.finishTime = this.getNow()
        params.finishBy = this.$store.state.user.id
      }
      updateDo(params).then(res => {
        if (res.code === 200) {
          item.status = !item.status
          this.listDo()
          this.getFinishToDoList()
        }
      })
    },
    /**
     * 右键点击
     */
    handleRightClick(event, item) {
      this.rightObject = item
      this.rightFunctions = [
        { id: 1, name: '编辑', icon: '编辑' },
        { id: 2, name: item.status ? '标记未完成' : '标记完成', icon: '正确' },
        { id: 3, name: '删除', icon: '删除' }
      ]
      this.rightFlag = true
      this.rightStyle = `top: ${Math.min(event.y, window.innerHeight - this.rightFunctions.length * 48)}px; left: ${Math.min(event.x - 180, window.innerWidth - 200)}px;`
    },
    /**
     * 右键操作
     */
    handleRightAction(item) {
      this.rightFlag = false
      switch (item.id) {
        case 1:
          this.openToDoDetails(this.rightObject)
          break
        case 2:
          this.changeStatus(this.rightObject)
          break
        case 3:
          this.handleDelete(this.rightObject)
          break
      }
    },
    /**
     * 关闭右键菜单
     */
    handleCloseRightClick() {
      this.rightFlag = false
    }
  }
}
</script>

<style lang="scss" scoped>
// ==================== 容器 ====================

.todo-page {
  height: calc(100vh - 84px);
  padding: 16px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.todo-tabs {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;

  :deep(.el-tabs__content) {
    flex: 1;
    overflow: hidden;
  }

  :deep(.el-tab-pane) {
    height: 100%;
  }
}

.todo-container {
  display: flex;
  height: 100%;
  background: var(--bg-body);
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif;
}

// 右侧主区域
.main-area {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.main-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow-y: auto;
  padding: 32px;

  &::-webkit-scrollbar {
    width: 6px;
  }

  &::-webkit-scrollbar-track {
    background: transparent;
  }

  &::-webkit-scrollbar-thumb {
    background: var(--border-primary);
    border-radius: 3px;
  }
}

// 右键菜单
.context-menu {
  position: fixed;
  background: var(--bg-card);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  padding: var(--space-2) 0;
  min-width: 180px;
  z-index: 9999;
  border: 1px solid var(--border-primary);

  .menu-item {
    display: flex;
    align-items: center;
    gap: var(--space-3);
    padding: var(--space-3) var(--space-4);
    font-size: var(--text-sm);
    color: var(--text-primary);
    cursor: pointer;
    transition: all var(--duration-normal) var(--ease-default);

    .menu-icon {
      font-size: var(--text-base);
      color: var(--text-secondary);
    }

    &:hover {
      background: var(--bg-hover);
      color: var(--color-primary);

      .menu-icon {
        color: var(--color-primary);
      }
    }
  }
}

// 右键菜单动画
.context-menu-enter-active,
.context-menu-leave-active {
  transition: all var(--duration-fast) var(--ease-default);
}

.context-menu-enter,
.context-menu-leave-to {
  opacity: 0;
  transform: scale(0.95) translateY(-8px);
}

// 768 窄屏适配：主从双栏自动切换为全宽列表 / 单列详情
@media (max-width: 991.98px) {
  .todo-page {
    height: auto;
    min-height: calc(100vh - 86px);
    padding: 12px;
  }

  .todo-tabs {
    overflow: visible;

    :deep(.el-tabs__content) {
      overflow: visible;
    }
  }

  .todo-container {
    flex-direction: column;
    height: auto;

    &.todo-container--detail {
      :deep(.sidebar) {
        display: none;
      }
    }
  }

  .main-area {
    overflow: visible;
  }

  .main-content {
    height: auto;
    overflow: visible;
    padding: 12px 0 24px;
  }
}

// 通知美化
::v-deep .el-notification {
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  border: none;
}

// 分页美化
::v-deep .pagination-container {
  padding: var(--space-4) 0 0;
}
</style>

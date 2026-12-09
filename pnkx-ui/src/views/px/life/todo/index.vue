<!--
 * @File: index
 * @Author: PHY
 * @Date: 2021/12/30 17:43
 * @Description: 待办事项 - Modern UI/UX Refactored
-->
<template>
  <div class="todo-page" :class="{ 'todo-page--list': activeTab === 'list' }">
    <el-tabs v-model="activeTab" class="todo-tabs">
      <el-tab-pane label="待办列表" name="list">
        <div class="todo-container" :class="{ 'todo-container--detail': detailSource === 'list' }">
          <todo-toolbar
            class="todo-list-toolbar"
            :nav-list="navList"
            :active-nav="activeNav"
            :label-options="labelOptions"
            :active-tag="activeTag"
            :options="options"
            :search-loading="searchLoading"
            @search="handleSearch"
            @open="handleChange"
            @select-nav="selectNav"
            @select-tag="handleSearchByLabel"
          />

          <div class="todo-workspace">
            <div ref="listArea" class="todo-list-area" v-loading="loading" aria-label="待办列表">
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
              <div v-if="listForbidden && !noFinishList.length && !finishList.length" class="pnkx-state-panel pnkx-state-panel--warning">
                <h2 class="pnkx-state-panel__title">当前账号无待办列表查看权限</h2>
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
                :compact="detailSource === 'list'"
                :selected-id="detailSource === 'list' ? lastDetailId : null"
                @add="addDo"
                @open="openToDoDetails"
                @contextmenu="handleRightClick"
                @change-status="changeStatus"
                @refresh-finish="getFinishToDoList"
                @clear-filter="selectNav('1')"
              />
            </div>

            <div ref="listDetailSlot" class="todo-detail-slot" />
          </div>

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
        </div>
      </el-tab-pane>
      <el-tab-pane label="看板视图" name="kanban">
        <div class="todo-container" :class="{ 'todo-container--detail': detailSource === 'kanban' }">
          <div class="todo-workspace todo-workspace--kanban">
            <todo-kanban
              v-if="activeTab === 'kanban'"
              ref="kanban"
              class="todo-kanban-area"
              :user-list="userList"
              :selected-id="detailSource === 'kanban' ? lastDetailId : null"
              @open="openToDoDetails"
              @created="refreshAfterChange"
            />
            <div ref="kanbanDetailSlot" class="todo-detail-slot" />
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
    <Teleport v-if="detailSource" :to="detailSource === 'kanban' ? $refs.kanbanDetailSlot : $refs.listDetailSlot">
      <section
        ref="detailArea"
        class="todo-detail-area"
        aria-label="待办详情"
        :aria-busy="detailLoading"
        v-loading="detailLoading"
      >
        <div v-if="detailError" class="pnkx-state-panel" :class="detailForbidden ? 'pnkx-state-panel--warning' : 'pnkx-state-panel--error'">
          <h2 class="pnkx-state-panel__title">{{ detailError }}</h2>
          <div class="pnkx-state-panel__actions">
            <el-button v-if="!detailForbidden && lastDetailId" type="primary" @click="openToDoDetails({ id: lastDetailId }, true)">重试</el-button>
            <el-button class="detail-back" @click="closeDetail">{{ backLabel }}</el-button>
          </div>
        </div>
        <todo-detail
          v-else-if="!detailLoading"
          :key="toDoDetails.id"
          :to-do-details="toDoDetails"
          v-model:time="toDoDetailsTime"
          :label-options="labelOptions"
          :user-list="userList"
          :tag-types="tagTypes"
          :picker-options="pickerOptions"
          :read-only="!canEditTodo"
          :saving="saving"
          :back-label="backLabel"
          @close="closeDetail"
          @save="saveToDo"
          @delete="handleDelete(toDoDetails)"
          @open-reminder="$refs.todoReminder.open()"
        />
      </section>
      <ReminderSetting
        v-if="!detailLoading && !detailError && toDoDetails.id"
        :key="toDoDetails.id"
        ref="todoReminder"
        source-type="todo"
        :source-id="toDoDetails.id"
        :source-name="toDoDetails.content"
        :event-time="toDoDetails.planEndTime"
      />
    </Teleport>
  </div>
</template>

<script>
import { listUser } from '@/api/system/user'
import { addDo, delDo, getDo, listDo, updateDo, getLabelList } from '@/api/px/life/todo'
import TodoKanban from './kanban.vue'
import TodoToolbar from './components/TodoToolbar.vue'
import TodoDetail from './components/TodoDetail.vue'
import TodoListPanel from './components/TodoListPanel.vue'
import ReminderSetting from '@/components/ReminderSetting'
import { isForbidden } from '@/utils/request'
import { isWorkbenchReturn, markWorkbenchChanged } from '@/views/homepage/workbench/routes'

export default {
  name: 'index',
  components: { TodoKanban, TodoToolbar, TodoDetail, TodoListPanel, ReminderSetting },
  data() {
    return {
      // 当前激活的 tab
      activeTab: 'list',
      // 新增按钮loading
      addButtonLoading: false,
      // 主区域loading
      loading: false,
      listRequest: 0,
      detailLoading: false,
      saving: false,
      listError: '',
      listForbidden: false,
      detailError: '',
      detailForbidden: false,
      lastDetailId: null,
      listSnapshot: null,
      detailSource: null,
      originalDetailStatus: false,
      linkedTodoId: null,
      detailRequest: 0,
      // 待办详情
      toDoDetails: {},
      // 待办详情时间
      toDoDetailsTime: [],
      activeNav: '1',
      activeTag: '',
      navList: [
        { key: '1', label: '全部', icon: 'List', count: 0 },
        { key: '2', label: '今天', icon: 'Calendar', count: 0 },
        { key: '3', label: '我负责的', icon: 'User', count: 0 },
        { key: '4', label: '我发起的', icon: 'EditPen', count: 0 }
      ],
      // 标签颜色
      tagTypes: ['', 'success', 'warning', 'danger', 'info'],
      // 未完成待办列表
      noFinishList: [],
      // 已完成待办列表
      finishList: [],
      // 已完成待办数量
      total: 0,
      // 待办内容
      toDoForm: {
        content: '',
        time: ''
      },
      searchRequest: 0,
      // 搜索加载标志
      searchLoading: false,
      // 待办事项选择项
      options: [],
      // 用户列表
      userList: [],
      // 时间选择快捷选项
      pickerOptions: {
        shortcuts: [
          { text: '一天', days: 1 },
          { text: '一周', days: 7 },
          { text: '一个月', days: 30 }
        ].map(({ text, days }) => ({
          text,
          value: () => {
            const start = new Date()
            const end = new Date()
            end.setDate(end.getDate() + days)
            return [start, end]
          }
        }))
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
      // 待办没有按钮权限配置；登录用户可创建，记录写权限由服务端数据域校验。
      return Boolean(this.$store.getters.id)
    },
    canEditTodo() {
      return Boolean(this.$store.getters.id)
    },
    backLabel() {
      if (this.detailSource === 'kanban') return '返回看板'
      return this.linkedTodoId && this.fromWorkbench ? '返回工作台' : '返回列表'
    },
    hasActiveFilter() {
      return this.activeNav !== '1' || Boolean(this.activeTag)
    },
    noFinishParams() {
      if (this.activeTag) return { status: '0', label: this.activeTag }
      if (this.activeNav === '2') {
        const today = this.getNow().slice(0, 10)
        return { status: '0', planStartTime: today + ' 00:00:00', planEndTime: today + ' 23:59:59' }
      }
      if (this.activeNav === '3') return { status: '0', performer: this.$store.state.user.id }
      if (this.activeNav === '4') return { status: '0', createBy: this.$store.state.user.id }
      return { status: '0' }
    }
  },
  mounted() {
    this.openLinkedTodo()
    this.listUser()
    this.getLabelList()
    this.retryLoad()
  },
  activated() {
    this.openLinkedTodo()
  },
  beforeRouteUpdate(to) {
    this.openLinkedTodo(to)
  },
  methods: {
    closeDetail() {
      this.detailRequest++
      const source = this.detailSource
      this.detailSource = null
      const snap = this.listSnapshot
      this.listSnapshot = null
      this.detailLoading = false
      this.detailError = ''
      this.detailForbidden = false
      if (source === 'list' && this.linkedTodoId) {
        this.linkedTodoId = null
        if (this.fromWorkbench) {
          this.$router.back()
          return
        }
        const query = { ...this.$route.query }
        delete query.id
        this.$router.replace({ path: this.$route.path, query })
      }
      this.$nextTick(() => {
        if (!snap || this.detailSource || this.activeTab !== source) return
        snap.scrollPositions.forEach(({ list, top, left }) => list.scrollTo({ top, left }))
        const fallback = source === 'kanban' ? '.kanban-toolbar input' : '.todo-list-heading'
        const target = this.findTodoRow(snap.todoId, source) || this.getSourceArea(source)?.querySelector(fallback)
        target?.focus({ preventScroll: true })
      })
    },
    getSourceArea(source) {
      return source === 'kanban' ? this.$refs.kanban?.$el : this.$refs.listArea
    },
    findTodoRow(id, source) {
      const rows = this.getSourceArea(source)?.querySelectorAll('[data-todo-id]') || []
      return [...rows].find(row => row.dataset.todoId === String(id))
    },
    refreshAfterChange() {
      this.retryLoad()
      this.getLabelList()
      this.$refs.kanban?.loadKanban()
      markWorkbenchChanged('pending')
    },
    retryLoad() {
      this.listDo()
      this.getFinishToDoList()
      if (this.hasActiveFilter) {
        const request = this.listRequest
        listDo({ status: '0' }).then(res => {
          if (request === this.listRequest) this.updateScopeCounts(res.rows || [])
        }).catch(() => {})
      }
    },
    openLinkedTodo(route = this.$route) {
      const id = route.query.id || route.params.id
      const previousId = this.linkedTodoId
      this.linkedTodoId = id
      if (id && String(id) !== String(previousId)) {
        this.activeTab = 'list'
        this.openToDoDetails({ id }, true)
      } else if (!id && previousId) {
        this.closeDetail()
      }
      if (route.query.create === '1' && this.canAddTodo) {
        this.activeTab = 'list'
        if (this.detailSource) this.closeDetail()
        this.$nextTick(() => this.$el.querySelector('.todo-input')?.focus())
      }
    },
    /**
     * 获取待办标签
     */
    getLabelList() {
      getLabelList().then(res => {
        this.labelOptions = (res.data || []).filter(tag => tag?.trim())
      })
    },
    /**
     * 选择待办
     */
    handleChange(value) {
      if (!value) return
      this.openToDoDetails({ id: value })
    },
    handleSearchByLabel(value) {
      this.activeNav = '1'
      this.activeTag = value
      this.listDo()
    },
    async handleSearch(value) {
      const request = ++this.searchRequest
      this.searchLoading = true
      try {
        const res = await listDo({ searchValue: value })
        if (request === this.searchRequest) this.options = res.rows || []
      } catch {
        if (request === this.searchRequest) this.options = []
      } finally {
        if (request === this.searchRequest) this.searchLoading = false
      }
    },
    /**
     * 删除待办
     */
    handleDelete(todo) {
      this.$confirm('确认删除该待办？', '删除提示', {
        type: 'warning'
      }).then(() => delDo(todo.id)).then(() => {
        this.$notify.success('删除成功')
        if (this.detailSource && String(this.lastDetailId) === String(todo.id)) this.closeDetail()
        this.refreshAfterChange()
      }).catch(() => {})
    },
    selectNav(index) {
      this.activeNav = index
      this.activeTag = ''
      this.listDo()
    },
    async saveToDo() {
      if (!this.canEditTodo || this.saving || !this.toDoDetails.content?.trim()) return
      const [start, end] = this.toDoDetailsTime
      if (start && end && start > end) {
        this.$message.warning('结束时间不能早于开始时间')
        return
      }
      const request = this.detailRequest
      const details = this.toDoDetails
      const params = {
        id: details.id,
        content: details.content,
        priority: details.priority,
        remark: details.remark,
        label: details.label.join(','),
        planStartTime: this.parseTime(start),
        planEndTime: this.parseTime(end)
      }
      if (details.status !== this.originalDetailStatus) {
        params.status = details.status
        params.kanbanStatus = details.status ? 2 : 0
        if (details.status) {
          params.finishTime = this.getNow()
          params.finishBy = this.$store.state.user.id
        }
      }
      this.saving = true
      try {
        const res = await updateDo(params)
        if (res.code === 200) {
          this.$notify.success('保存成功')
          if (request === this.detailRequest) this.closeDetail()
          this.refreshAfterChange()
        }
      } catch {
        // 请求层已提示失败，保留编辑内容以便重试。
      } finally {
        this.saving = false
      }
    },
    async openToDoDetails(toDo, force = false) {
      const source = this.activeTab
      if (this.detailSource === source && String(this.lastDetailId) === String(toDo.id) && !force && !this.detailError) return
      if (this.detailSource !== source) {
        const selector = source === 'kanban' ? '.kanban-board, .column-body' : '.todo-items'
        const lists = this.getSourceArea(source)?.querySelectorAll(selector) || []
        this.listSnapshot = {
          scrollPositions: Array.from(lists, list => ({ list, top: list.scrollTop, left: list.scrollLeft }))
        }
      }
      this.listSnapshot.todoId = toDo.id
      this.lastDetailId = toDo.id
      this.detailError = ''
      this.detailForbidden = false
      const request = ++this.detailRequest
      this.detailLoading = true
      this.detailSource = source
      try {
        const res = await getDo(toDo.id)
        if (request !== this.detailRequest) return
        if (!res.data) {
          this.detailError = '这条待办已不存在'
          return
        }
        this.originalDetailStatus = Boolean(res.data.status)
        this.toDoDetails = {
          ...res.data,
          status: this.originalDetailStatus,
          priority: res.data.priority ?? 0,
          performer: res.data.performer ? String(res.data.performer).split(',').map(Number) : [],
          label: res.data.label ? String(res.data.label).split(',') : []
        }
        this.toDoDetailsTime = [
          res.data.planStartTime ? new Date(res.data.planStartTime.replace(' ', 'T')) : '',
          res.data.planEndTime ? new Date(res.data.planEndTime.replace(' ', 'T')) : ''
        ]
      } catch (error) {
        if (request !== this.detailRequest) return
        this.detailForbidden = isForbidden(error)
        this.detailError = this.detailForbidden ? '当前账号只能查看授权待办' : '待办详情暂时无法读取'
      } finally {
        if (request === this.detailRequest) {
          this.detailLoading = false
          await this.$nextTick()
          // 备注编辑器挂载后才填入内容，等它完成再定位详情。
          await this.$nextTick()
          const area = this.$refs.detailArea
          if (request === this.detailRequest && this.activeTab === source && area) {
            area.scrollTop = 0
            this.findTodoRow(toDo.id, source)?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
            area.querySelector('.detail-back')?.focus({ preventScroll: true })
          }
        }
      }
    },
    /**
     * 新建待办
     */
    async addDo() {
      const content = this.toDoForm.content.trim()
      if (!this.canAddTodo || !content || this.addButtonLoading) return
      this.addButtonLoading = true
      const params = {
        content,
        planStartTime: this.toDoForm.time ? this.parseTime(this.toDoForm.time[0]) : '',
        planEndTime: this.toDoForm.time ? this.parseTime(this.toDoForm.time[1]) : ''
      }
      try {
        const res = await addDo(params)
        if (res.code === 200) {
          this.$notify.success('新增成功')
          markWorkbenchChanged('pending')
          this.retryLoad()
          this.toDoForm = { content: '', time: '' }
        }
      } catch {
        // 请求层已提示失败，保留输入内容以便重试。
      } finally {
        this.addButtonLoading = false
      }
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
    async listDo() {
      const request = ++this.listRequest
      const params = this.noFinishParams
      this.loading = true
      try {
        const res = await listDo(params)
        if (request !== this.listRequest) return
        this.noFinishList = res.rows || []
        this.listError = ''
        this.listForbidden = false
        if (!this.hasActiveFilter) this.updateScopeCounts(this.noFinishList)
      } catch (error) {
        if (request !== this.listRequest) return
        this.listForbidden = isForbidden(error)
        this.listError = this.listForbidden ? '当前账号无权查看待办列表' : '待办列表暂时无法刷新'
      } finally {
        if (request === this.listRequest) this.loading = false
      }
    },
    updateScopeCounts(rows) {
      const now = this.getNow()
      const userId = String(this.$store.state.user.id)
      const pending = rows.filter(item => !item.status)
      const counts = [
        pending.length,
        pending.filter(item => item.planStartTime && item.planEndTime && item.planStartTime < now && item.planEndTime > now).length,
        pending.filter(item => String(item.performer).split(',').includes(userId)).length,
        pending.filter(item => String(item.createBy) === userId).length
      ]
      this.navList.forEach((nav, index) => { nav.count = counts[index] })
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
          this.retryLoad()
        }
      })
    },
    /**
     * 右键点击
     */
    handleRightClick(event, item) {
      if (!this.canEditTodo) return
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
.todo-page {
  height: 100%;
  min-height: 0;
  padding: 16px;
  display: flex;
  flex-direction: column;
}

.todo-page--list { flex: 1; }

.todo-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;

  :deep(.el-tabs__content) {
    flex: 1;
    min-height: 0;
  }

  :deep(.el-tab-pane) { height: 100%; }
}

.todo-container {
  container: todo-workspace / inline-size;
  display: flex;
  flex-direction: column;
  height: 100%;
  gap: 14px;
}

.todo-list-toolbar { flex-shrink: 0; }

.todo-detail-slot { display: contents; }

.todo-kanban-area {
  min-width: 0;
  min-height: 0;
}

.todo-workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  flex: 1;
  align-items: stretch;
  min-height: 0;
  gap: 14px;
}

.todo-list-area,
.todo-detail-area {
  min-width: 0;
  min-height: 0;
}

.todo-list-area {
  display: flex;
  flex-direction: column;
  overflow: clip;
}

.todo-list-area > .pnkx-state-banner {
  flex-shrink: 0;
  margin-bottom: 12px;
}

.todo-detail-area {
  container: todo-detail / inline-size;
  overflow: auto;
  scrollbar-width: thin;
  scrollbar-color: var(--pnkx-border) transparent;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  background: var(--pnkx-surface);
}

@container todo-workspace (min-width: 940px) {
  .todo-container--detail .todo-workspace {
    grid-template-columns: minmax(318px, 2fr) minmax(0, 3fr);

    &--kanban { grid-template-columns: minmax(0, 2fr) minmax(0, 1fr); }
  }
}

@container todo-workspace (width < 940px) {
  .todo-container--detail {
    .todo-list-toolbar,
    .todo-list-area,
    .todo-kanban-area { display: none; }
  }
}

@media (max-width: 768px) {
  .todo-page { padding: 10px; }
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

</style>

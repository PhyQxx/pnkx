<!--
 * @File: index
 * @Author: PHY
 * @Date: 2021/12/30 17:43
 * @Description: 笔记 - Modern UI/UX Refactored
-->
<template>
  <div class="note-page">
    <share-dialog ref="sharing" />
    <div v-if="activeTab === 'note' && canCreate" class="note-page-actions">
      <el-button icon="FolderAdd" @click="handleAdd(true)">新建文件夹</el-button>
      <el-button type="primary" icon="Plus" @click="handleAdd(false)">新建笔记</el-button>
    </div>
    <el-tabs v-model="activeTab" class="note-tabs">
      <el-tab-pane label="我的笔记" name="note">
        <div class="note-container" :class="{ 'is-narrow': isNarrow }">
    <!-- 左侧目录面板 -->
    <note-sidebar
      v-show="!isNarrow || narrowView === 'list'"
      ref="noteSidebar"
      v-model="searchCode"
      :params="params"
      :list="list"
      :list-loading="listLoading"
      :list-error="listError"
      :active-key="itemKey(active)"
      :regex="regex"
      @back="handleBack"
      @search="handleSearch"
      @clear-search="handleClearSearch"
      @retry-list="getFolderList"
      @breadcrumb="handleBreadcrumbItem"
      @open="handleOpen"
      @contextmenu="handleEditNote"
      @drag="drag"
      @drop="drop"
    />

    <!-- 右侧预览区域 -->
    <note-editor
      v-show="!isNarrow || narrowView === 'detail'"
      :active-type="active.type"
      :editor="editor"
      :note="note"
      :read-only="!!note.shared && !note.editable"
      :loading="loading"
      :save-error="saveError"
      :show-back="isNarrow"
      @back-to-list="handleBackToList"
      @save="handleSaveNote"
    />

    <!-- 新增/编辑文件夹对话框 -->
    <el-dialog
      :title="folderForm.id ? '编辑文件夹' : '新建文件夹'"
      v-model="folderVisible"
      width="min(480px, calc(100vw - 24px))"
      custom-class="modern-dialog"
      :modal-append-to-body="true"
    >
      <el-form 
        ref="folderForm" 
        :rules="folderRules" 
        :model="folderForm" 
        label-position="top"
        class="modern-form"
      >
        <el-form-item label="文件夹名称" prop="name">
          <el-input 
            v-model="folderForm.name" 
            placeholder="请输入文件夹名称"
            autofocus
          />
        </el-form-item>
        <el-form-item label="上级文件夹" prop="parentId">
          <el-cascader
            v-model="folderForm.parentId"
            :options="treeList"
            :show-all-levels="false"
            :props="props"
            placeholder="选择上级文件夹"
            clearable
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input 
            v-model="folderForm.order" 
            placeholder="数字越小越靠前" 
            type="number"
          />
        </el-form-item>
        <el-form-item label="阅读密码">
          <el-input 
            v-model="folderForm.password" 
            placeholder="设置访问密码（可选）"
            show-password
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="folderVisible = false" class="btn-cancel">
            取消
          </el-button>
          <el-button 
            type="primary" 
            @click="handleAddFolder" 
            :loading="folderSaveLoading"
            class="btn-confirm"
          >
            确定
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 移动笔记对话框 -->
    <el-dialog
      title="移动到"
      v-model="moveNoteVisible"
      width="min(480px, calc(100vw - 24px))"
      custom-class="modern-dialog"
    >
      <div class="move-source">
        <svg-icon 
          :icon-class="source.type === 'folder' ? '文件夹' : '编辑02'" 
          class="source-icon"
        />
        <span>{{ source.name || source.title }}</span>
        <svg-icon v-if="source.password" icon-class="验证码" class="lock-icon" />
      </div>
      <div class="move-target">
        <p class="move-label">选择目标文件夹：</p>
        <el-cascader-panel 
          :options="treeList"
          @change="handleChangMoveTarget"
          :props="props"
        />
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="moveNoteVisible = false" class="btn-cancel">
            取消
          </el-button>
          <el-button 
            type="primary" 
            @click="handleMoveNote" 
            :loading="moveNoteLoading"
            class="btn-confirm"
          >
            移动
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 右键菜单 -->
    <Teleport to="body">
    <transition name="context-menu">
      <div 
        v-if="rightFlag" 
        ref="contextMenu"
        class="note-context-menu"
        role="menu"
        @contextmenu.prevent
        :style="rightStyle"
        v-clickOutSide="handleCloseEditNote"
      >
        <button
          type="button"
          role="menuitem"
          v-for="item in rightFunctions"
          :key="item.id"
          class="menu-item"
          @click="handleRightClick(item)"
        >
          <el-icon class="menu-icon" aria-hidden="true"><component :is="item.icon" /></el-icon>
          <span>{{ item.name }}</span>
        </button>
      </div>
    </transition>
    </Teleport>
        </div>
      </el-tab-pane>
      <!-- lazy 首次激活才挂载，后续由 TabPane 隐藏，保留 iframe 会话。 -->
      <el-tab-pane label="Obsidian 笔记" name="obsidian" lazy>
        <section class="obsidian-workspace">
          <div class="obsidian-toolbar">
            <el-button :href="obsidianUrl" tag="a" target="_blank" rel="noopener noreferrer" icon="TopRight">
              在新窗口打开 Obsidian
            </el-button>
          </div>
          <iframe class="obsidian-frame" :src="obsidianUrl" title="Obsidian 笔记"
            allow="clipboard-read; clipboard-write; fullscreen" />
        </section>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script>
import {
  receivedShares,
  browseShare,
  addFolder,
  addNote,
  delFolder,
  delNote,
  getFolder,
  getNote,
  listFolder,
  treeList,
  updateFolder,
  updateNote
} from '@/api/px/life/note'
import ShareDialog from './components/ShareDialog.vue'
import DOMPurify from 'dompurify'
import NoteSidebar from './components/NoteSidebar.vue'
import NoteEditor from './components/NoteEditor.vue'
import { useNarrowScreen } from '@/composables/useNarrowScreen'

export default {
  name: 'Note',
  components: { NoteSidebar, NoteEditor, ShareDialog },
  setup() {
    const { isNarrow } = useNarrowScreen(992)
    return { isNarrow }
  },
  data() {
    return {
      narrowView: 'list',
      savedListScrollTop: 0,
      listError: '',
      saveError: '',
      obsidianUrl: import.meta.env.VITE_OBSIDIAN_URL || 'https://ob.pnkx.top:8/',
      // 当前激活的 tab
      activeTab: 'note',
      // 右键窗口样式
      rightStyle: '',
      // 右键窗口标志
      rightFlag: false,
      menuTrigger: null,
      // 右键功能
      rightFunctions: [],
      // 移动笔记弹框标志
      moveNoteVisible: false,
      // 移动笔记loading标志
      moveNoteLoading: false,
      // 来源
      source: {},
      // 目标
      target: undefined,
      // 文件列表加载标志
      listLoading: false,
      // 文件夹弹框标志
      folderVisible: false,
      // 文件夹保存按钮
      folderSaveLoading: false,
      // 笔记获取标志
      loading: false,
      // 文件夹表单
      folderForm: {},
      // 文件夹规则
      folderRules: {
        name: [
          { required: true, message: '请输入文件夹名称', trigger: 'blur' }
        ]
      },
      // 树形文件夹
      treeList: [],
      // 树形对应
      props: {
        checkStrictly: true,
        value: 'id',
        label: 'name'
      },
      // 去除html正则
      regex: /(<([^>]+)>)/ig,
      // 搜索关键字
      searchCode: '',
      // 文件夹列表
      list: [],
      // 笔记
      note: {
        title: '',
        content: '',
        richText: ''
      },
      // 查询列表参数
      params: this.getLocal('noteFolder') || [{ parentId: 0, breadcrumb: '我的笔记' }],
      // 选择ID
      active: {},
      // 搜索延时任务
      searchTimer: undefined,
      // 拖动目标对象
      dragObject: {},
      // 右键选中对象
      rightObject: {},
      // 首次获取
      firstGet: true,
      // 编辑器
      editor: true,
      // 笔记缓存
      noteCache: undefined,
      listRequest: 0,
      noteRequest: 0
    }
  },
  mounted() {
    window.addEventListener('resize', this.handleCloseEditNote)
    window.addEventListener('scroll', this.handleCloseEditNote, true)
    window.addEventListener('keydown', this.handleMenuKeydown)
    if (this.$route.query.noteId) {
      this.params = [{ parentId: 0, breadcrumb: '我的笔记' }]
      this.handleOpenNote(this.$route.query.noteId)
    } else {
      this.getFolderList()
    }
  },
  beforeUnmount() {
    window.removeEventListener('resize', this.handleCloseEditNote)
    window.removeEventListener('scroll', this.handleCloseEditNote, true)
    window.removeEventListener('keydown', this.handleMenuKeydown)
  },
  deactivated() {
    this.handleCloseEditNote()
  },
  computed: {
    canCreate() { return !this.params.at(-1)?.shareId }
  },
  watch: {
    activeTab() { this.handleCloseEditNote() },
    isNarrow(narrow) {
      if (!narrow) this.narrowView = 'list'
    },
    params(newDate) {
      this.setLocal('noteFolder', newDate)
    },
    note: {
      handler(newValue) {
        if (this.firstGet || (newValue.shared && !newValue.editable) || JSON.stringify(this.noteCache) === JSON.stringify(newValue)) return
        this.$debounce(() => {
          this.handleSaveNote()
        }, 2000)()
      },
      deep: true
    }
  },
  methods: {
    itemKey(item) {
      return `${item.shared ? 'shared' : 'own'}-${item.type}-${item.id}`
    },
    sharedItem(item, grant) {
      return { ...item, name: item.type === 'folder' ? item.title : undefined,
        shared: true, shareId: grant.shareId, permission: grant.permission }
    },
    /**
     * 点击面包屑
     */
    handleBreadcrumbItem(index) {
      this.params = this.params.slice(0, index + 1)
      this.getFolderList()
    },
    /**
     * 关闭右键弹框
     */
    handleMenuKeydown(event) {
      if (event.key === 'Escape' && this.rightFlag) {
        this.menuTrigger?.focus()
        this.handleCloseEditNote()
      }
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 's' && this.activeTab === 'note' && this.active.type === 'note') {
        event.preventDefault()
        this.handleSaveNote()
      }
    },
    handleClearSearch() {
      clearTimeout(this.searchTimer)
      this.searchCode = ''
      this.getFolderList()
    },
    handleBackToList() {
      this.narrowView = 'list'
      const activeKey = this.itemKey(this.active)
      const scrollTop = this.savedListScrollTop
      this.$nextTick(() => {
        this.$refs.noteSidebar?.restoreScroll?.(scrollTop, activeKey)
      })
    },
    handleCloseEditNote() {
      this.rightFlag = false
      this.menuTrigger = null
    },
    /**
     * 点击右键功能
     */
    handleRightClick(item) {
      switch (item.id) {
        case 8:
          this.$refs.sharing.open(this.rightObject)
          break
        case 1:
          this.handleAdd(false)
          break
        case 2:
          this.handleAdd(true)
          break
        case 3:
          this.handleEdit(this.rightObject)
          break
        case 4:
          this.handleOpen(this.rightObject, true)
          break
        case 5:
          this.source = this.rightObject
          this.moveNoteVisible = true
          break
        case 6:
          this.handleDeleteFolder(this.rightObject)
          break
        case 7:
          this.handleDeleteNote(this.rightObject)
          break
      }
      this.handleCloseEditNote()
    },
    /**
     * 移动笔记或文件夹
     */
    handleMoveNote() {
      if (!this.target) {
        this.$notify.warning('请选择移动目标文件夹')
      } else if (this.source.folder === this.target) {
        this.$notify.warning('请勿选择原来的文件夹')
      } else {
        this.moveNoteLoading = true
        if (this.source.type === 'folder') {
          this.source.parentId = this.target
          updateFolder(this.source).then(res => {
            this.moveNoteLoading = false
            this.moveNoteVisible = false
            this.getFolderList()
          })
        } else if (this.source.type === 'note') {
          this.source.folder = this.target
          updateNote(this.source).then(res => {
            this.moveNoteLoading = false
            this.moveNoteVisible = false
            this.getFolderList(res.data)
          })
        }
      }
    },
    /**
     * 选中移动目标
     */
    handleChangMoveTarget(target) {
      this.target = target[target.length - 1]
    },
    /**
     * 右键编辑笔记
     */
    handleEditNote(event, note) {
      if (note.shared || (note === 'empty' && this.params.at(-1).shareId)) {
        this.rightFlag = false
        return
      }
      if (note === 'empty') {
        this.rightFunctions = [
          { id: 1, name: '新建笔记', icon: 'DocumentAdd' },
          { id: 2, name: '新建文件夹', icon: 'FolderAdd' }
        ]
      } else {
        if (note.type === 'folder') {
          this.rightFunctions = [
            { id: 1, name: '新建笔记', icon: 'DocumentAdd' },
            { id: 2, name: '新建文件夹', icon: 'FolderAdd' },
            { id: 3, name: '编辑', icon: 'EditPen' },
            { id: 8, name: '共享', icon: 'Share' },
            { id: 5, name: '移动到', icon: 'FolderOpened' },
            { id: 6, name: '删除', icon: 'Delete' }
          ]
        } else if (note.type === 'note') {
          this.rightFunctions = [
            { id: 1, name: '新建笔记', icon: 'DocumentAdd' },
            { id: 2, name: '新建文件夹', icon: 'FolderAdd' },
            { id: 4, name: '编辑', icon: 'EditPen' },
            { id: 8, name: '共享', icon: 'Share' },
            { id: 5, name: '移动到', icon: 'FolderOpened' },
            { id: 7, name: '删除', icon: 'Delete' }
          ]
        }
        this.rightObject = note
      }
      this.menuTrigger = event.trigger || null
      this.rightStyle = { visibility: 'hidden', left: '0px', top: '0px' }
      this.rightFlag = true
      const { clientX, clientY } = event
      this.$nextTick(() => {
        const menu = this.$refs.contextMenu
        if (!this.rightFlag || !menu) return
        const { width, height } = menu.getBoundingClientRect()
        const left = Math.max(8, Math.min(clientX, window.innerWidth - width - 8))
        const top = Math.max(8, Math.min(clientY, window.innerHeight - height - 8))
        this.rightStyle = { left: `${left}px`, top: `${top}px` }
        if (this.menuTrigger) this.$nextTick(() => menu.querySelector('button')?.focus({ preventScroll: true }))
      })
    },
    /**
     * 拖动结束
     */
    drop(event, data) {
      if (data.shared || this.dragObject.shared || this.params.at(-1).shareId) return
      if (data.name) {
        if (this.dragObject.type === 'folder') {
          this.listLoading = true
          this.dragObject.parentId = data.id
          updateFolder(this.dragObject).then(res => {
            this.listLoading = false
            this.getFolderList()
          })
        } else if (this.dragObject.type === 'note') {
          this.listLoading = true
          this.dragObject.folder = data.id
          updateNote(this.dragObject).then(res => {
            this.listLoading = false
            this.getFolderList()
          })
        }
      }
    },
    /**
     * 拖动开始
     */
    drag(event, data) {
      this.dragObject = data.shared ? {} : data
    },
    /**
     * 搜索
     */
    handleSearch() {
      clearTimeout(this.searchTimer)
      this.searchTimer = setTimeout(() => this.getFolderList(), 500)
    },
    /**
     * 删除笔记
     */
    handleDeleteNote(note) {
      this.$confirm(`确认删除《${note.title}》笔记?`, '删除', {
        type: 'warning'
      }).then(() => {
        return delNote(note.id)
      }).then(() => {
        this.getFolderList()
        this.$notify.success('删除成功')
      })
    },
    /**
     * 保存笔记
     */
    handleSaveNote() {
      const note = JSON.parse(JSON.stringify(this.note))
      if (!note.id || (note.shared && !note.editable)) return
      const document = new DOMParser().parseFromString(note.richText || '', 'text/html')
      note.content = document.body.textContent || ''
      const payload = note.shared
        ? { id: note.id, title: note.title, content: note.content, richText: note.richText }
        : note
      this.saveError = ''
      updateNote(payload).then(() => {
        if (this.note.id === note.id) this.noteCache = JSON.parse(JSON.stringify(note))
        this.$notify.success('保存成功')
        const index = this.list.findIndex(item => item.type === 'note' && item.id === note.id)
        if (index >= 0) this.list.splice(index, 1, { ...this.list[index], type: 'note', ...note })
      }).catch(err => {
        this.saveError = (err && err.message) || '保存失败，本地编辑内容已保留，请重试'
      })
    },
    /**
     * 删除文件夹
     */
    handleDeleteFolder(folder) {
      this.$confirm(`确认删除《${folder.name}》文件夹?`, '删除', {
        type: 'warning'
      }).then(() => {
        return delFolder(folder.id)
      }).then(() => {
        this.getFolderList()
        this.$notify.success('删除成功')
      })
    },
    /**
     * 编辑文件夹
     */
    handleEdit(one) {
      getFolder(one.id).then(res => {
        this.folderForm = res.data
        this.folderVisible = true
      })
    },
    /**
     * 新增文件夹或者文件
     */
    handleAdd(flag) {
      if (!this.canCreate) return
      if (flag) {
        this.folderForm = {}
        this.folderForm.parentId = this.params[this.params.length - 1].parentId
        this.folderVisible = true
      } else {
        addNote({
          title: '无标题笔记',
          content: '笔记内容···',
          richText: '笔记内容···',
          folder: this.params[this.params.length - 1].parentId
        }).then(res => {
          clearTimeout(this.searchTimer)
          this.searchCode = ''
          this.getFolderList(res.data)
        })
      }
    },
    /**
     * 新增文件夹
     */
    handleAddFolder() {
      this.folderSaveLoading = true
      this.$refs['folderForm'].validate(valid => {
        if (valid) {
          if (Array.isArray(this.folderForm.parentId)) {
            this.folderForm.parentId = this.folderForm.parentId[this.folderForm.parentId.length - 1]
          }
          if (this.folderForm.id) {
            updateFolder(this.folderForm).then(() => {
              this.$notify.success('修改文件夹成功')
              this.folderVisible = false
              this.folderSaveLoading = false
              this.getFolderList()
            })
          } else {
            addFolder(this.folderForm).then(res => {
              this.$notify.success('新增文件夹成功')
              this.folderVisible = false
              this.folderSaveLoading = false
              this.getFolderList()
            })
          }
        }
      })
    },
    /**
     * 返回上级
     */
    handleBack() {
      if (this.params.length > 1) {
        this.params.pop()
        this.getFolderList()
      } else {
        this.params = [{ parentId: 0, breadcrumb: '我的笔记' }]
        this.getFolderList()
      }
    },
    /**
     * 打开文件或文件夹
     */
    handleOpen(one, clickFlag) {
      if (one.type === 'folder') {
        const enterFolder = () => {
          this.params.push({ parentId: one.id, breadcrumb: one.name, shareId: one.shareId, permission: one.permission })
          this.getFolderList()
        }
        if (one.password) {
          this.$prompt('请输入阅读密码', '提示', {
            confirmButtonText: '确定',
            cancelButtonText: '取消',
            inputPattern: /\S/,
            inputValidator: value => one.password === value,
            inputErrorMessage: '阅读密码不正确'
          }).then(enterFolder).catch(() => {})
        } else {
          enterFolder()
        }
        return
      }
      if (this.isNarrow) {
        this.savedListScrollTop = this.$refs.noteSidebar?.getScrollTop?.() || 0
        this.narrowView = 'detail'
      }
      if (clickFlag || this.itemKey(this.active) !== this.itemKey(one)) {
        this.active = one
        this.handleOpenNote(one.id, one)
      }
    },
    /**
     * 获取文件目录
     */
    async getFolderList(data) {
      const request = ++this.listRequest
      this.noteRequest++
      this.firstGet = true
      this.saveError = ''
      this.note = {}
      this.active = {}
      this.loading = false
      this.listLoading = true
      this.listError = ''
      const folder = this.params.at(-1)
      const keyword = this.searchCode.trim()
      try {
        let items
        if (folder.shareId) {
          const res = await browseShare(folder.shareId, null, { type: 'folder', id: folder.parentId })
          items = res.data.children.map(item => this.sharedItem(item, folder))
          if (keyword) items = items.filter(item => (item.title || '').toLowerCase().includes(keyword.toLowerCase()))
        } else {
          const [own, received] = await Promise.all([
            listFolder(keyword ? { name: keyword } : folder),
            (!folder.parentId || keyword) ? receivedShares() : Promise.resolve({ data: [] })
          ])
          items = own.rows.map(item => ({ ...item, type: item.name != null ? 'folder' : 'note' }))
          const shared = new Map()
          for (const grant of received.data) {
            if (keyword && !(grant.title || '').toLowerCase().includes(keyword.toLowerCase())) continue
            const key = `${grant.resource_type}-${grant.resource_id}`
            if (!shared.has(key) || grant.permission === 'edit') {
              shared.set(key, this.sharedItem({ id: grant.resource_id, type: grant.resource_type, title: grant.title },
                { shareId: grant.id, permission: grant.permission }))
            }
          }
          items.push(...shared.values())
        }
        if (request !== this.listRequest) return
        this.list = items
        const selected = data && items.find(item => item.id === data.id && item.type === (data.type || 'note') && !item.shared)
        if (selected?.type === 'note') {
          this.handleOpen(selected)
        } else if (!this.isNarrow && !items.some(item => item.type === 'folder')) {
          const firstNote = items.find(item => item.type === 'note')
          if (firstNote) this.handleOpen(firstNote)
        }
      } catch (err) {
        if (request === this.listRequest) {
          this.list = []
          this.listError = (err && err.message) || '笔记目录加载失败，请重试'
        }
      } finally {
        if (request === this.listRequest) this.listLoading = false
      }
      if (!folder.shareId) treeList().then(res => { this.treeList = res.data })
    },
    /** 打开个人或共享笔记，权限以服务器当前响应为准。 */
    async handleOpenNote(id, item = {}) {
      const request = ++this.noteRequest
      this.firstGet = true
      this.saveError = ''
      this.loading = true
      this.editor = false
      this.note = {}
      try {
        const res = item.shared
          ? await browseShare(item.shareId, null, { type: 'note', id })
          : await getNote(id)
        if (request !== this.noteRequest) return
        const note = { ...res.data, shared: !!item.shared, shareId: item.shareId }
        if (item.shared) {
          note.richText = DOMPurify.sanitize(note.richText || '')
          if (note.editable && !note.richText) {
            note.richText = (note.content || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/\n/g, '<br>')
          }
        }
        this.active = { ...item, ...note, type: 'note' }
        this.note = note
        this.noteCache = JSON.parse(JSON.stringify(note))
        this.editor = true
        await this.$nextTick()
        if (request === this.noteRequest) this.firstGet = false
      } catch {
        if (request === this.noteRequest) this.active = {}
      } finally {
        if (request === this.noteRequest) this.loading = false
      }
    }

  }
}
</script>

<style lang="scss" scoped>
.obsidian-workspace {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  background: var(--pnkx-surface);
  overflow: hidden;
}
.obsidian-toolbar {
  display: flex;
  justify-content: flex-end;
  padding: 10px 14px;
  border-bottom: 1px solid var(--pnkx-border);
}
.obsidian-frame {
  width: 100%;
  flex: 1;
  min-height: 0;
  border: 0;
  background: var(--el-bg-color);
}
.note-context-menu {
  position: fixed;
  z-index: 3000;
  width: min(200px, calc(100vw - 16px));
  max-height: calc(100vh - 16px);
  overflow-y: auto;
  box-sizing: border-box;
  padding: 6px;
  border: 1px solid var(--border-primary, #e5e7eb);
  border-radius: 10px;
  background: var(--bg-card, #fff);
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.14);

  .menu-item {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 100%;
    height: 40px;
    padding: 0 12px;
    border: 0;
    border-radius: 6px;
    background: transparent;
    color: var(--text-primary, #303133);
    font: inherit;
    font-size: 14px;
    text-align: left;
    cursor: pointer;

    &:hover, &:focus-visible {
      background: var(--bg-hover, #f2f6fc);
      color: var(--color-primary, #409eff);
    }
  }
  .menu-icon { font-size: 16px; flex-shrink: 0; }
}
.context-menu-enter-active, .context-menu-leave-active { transition: opacity 0.12s; }
.context-menu-enter-from, .context-menu-leave-to { opacity: 0; }

// ==================== 容器 ====================

.note-page {
  display: grid;
  flex: 1;
  grid-template-columns: minmax(0, 1fr) auto;
  grid-template-rows: auto minmax(0, 1fr);
  row-gap: 12px;
  min-height: 0;
  min-width: 0;
  padding: 16px clamp(12px, 1.8vw, 28px) 18px;
  color: var(--pnkx-text);
}

.note-page-actions {
  grid-area: 1 / 2;
  display: flex;
  align-items: center;
  gap: 8px;
  padding-inline-start: 12px;
  border-bottom: 1px solid var(--pnkx-border);

  .el-button + .el-button { margin-left: 0; }
}

.note-tabs {
  display: contents;

  :deep(.el-tabs__header) {
    grid-area: 1 / 1;
    min-width: 0;
    margin: 0;
  }

  :deep(.el-tabs__nav-wrap::after) {
    height: 1px;
    background: var(--pnkx-border);
  }

  :deep(.el-tabs__item) {
    gap: 6px;
    font-weight: 600;
  }

  :deep(.el-tabs__content) {
    grid-area: 2 / 1 / 3 / -1;
    min-width: 0;
    min-height: 0;
  }

  :deep(.el-tab-pane) {
    height: 100%;
  }
}

.note-container {
  display: grid;
  grid-template-columns: clamp(296px, 23%, 344px) minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  height: 100%;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  background: var(--pnkx-surface);
  overflow: hidden;

  &.is-narrow { grid-template-columns: minmax(0, 1fr); }
  &:not(.is-narrow) :deep(.note-sidebar) { border-right: 1px solid var(--pnkx-border); }
}

@media (max-width: 540px) {
  .note-page { padding: 10px; }
  .note-tabs :deep(.el-tabs__item) { padding-inline: 8px; }
  .note-page-actions { gap: 6px; padding-inline-start: 6px; }
  .note-page-actions .el-button { padding-inline: 8px; }
}

// 对话框样式覆盖
::v-deep .modern-dialog {
  border-radius: var(--radius-lg) !important;
  overflow: hidden;
  box-shadow: var(--shadow-lg) !important;

  .el-dialog__header {
    padding: var(--space-5) 24px var(--space-4);
    border-bottom: 1px solid var(--border-primary);
    background: var(--bg-card);

    .el-dialog__title {
      font-size: var(--text-lg);
      font-weight: var(--font-semibold);
      color: var(--text-primary);
    }
  }

  .el-dialog__body {
    padding: 24px;
  }

  .el-dialog__footer {
    padding: var(--space-4) 24px var(--space-5);
    border-top: 1px solid var(--border-primary);
    background: var(--bg-body);
  }
}

// 表单样式
.modern-form {
  ::v-deep .el-form-item {
    margin-bottom: var(--space-5);

    .el-form-item__label {
      font-size: var(--text-sm);
      font-weight: var(--font-semibold);
      color: var(--text-secondary);
      padding-bottom: var(--space-2);
    }

    .el-input__inner {
      border-radius: var(--radius-sm);
      border-color: var(--border-primary);
      transition: all var(--duration-normal) var(--ease-default);

      &:focus {
        border-color: var(--color-primary);
        box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.12);
      }
    }

    .el-cascader {
      width: 100%;
    }
  }
}

// 对话框按钮
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: var(--space-3);

  .btn-cancel {
    border-radius: var(--radius-sm);
    padding: 10px 20px;
    transition: all var(--duration-normal) var(--ease-default);

    &:hover {
      background: var(--bg-hover);
    }
  }

  .btn-confirm {
    border-radius: var(--radius-sm);
    padding: 10px 24px;
    background: var(--color-primary);
    border: none;
    transition: all var(--duration-normal) var(--ease-default);

    &:hover {
      opacity: 0.9;
      transform: translateY(-1px);
    }
  }
}

// 移动对话框
.move-source {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-4);
  background: var(--bg-hover);
  border-radius: var(--radius-md);
  margin-bottom: var(--space-4);

  .source-icon {
    font-size: var(--text-xl);
    color: var(--color-primary);
  }

  span {
    flex: 1;
    font-size: var(--text-sm);
    font-weight: var(--font-semibold);
    color: var(--text-primary);
  }

  .lock-icon {
    font-size: var(--text-sm);
    color: var(--text-tertiary);
  }
}

.move-target {
  .move-label {
    font-size: var(--text-sm);
    color: var(--text-secondary);
    margin-bottom: var(--space-3);
  }

  ::v-deep .el-cascader-panel {
    border: 1px solid var(--border-primary);
    border-radius: var(--radius-sm);
    overflow: hidden;
  }
}

// Loading 美化
:deep(.el-loading-mask) {
  background-color: var(--el-mask-color);
  backdrop-filter: blur(4px);
}

// 通知美化
::v-deep .el-notification {
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  border: none;
}
</style>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElButton, ElIcon, ElInput } from 'element-plus'
import { ArrowLeft, Delete, EditPen, Folder, Message, Plus, Position, Search, Star, Warning, Select, Promotion, RefreshLeft, Document } from '@element-plus/icons-vue'

const props = defineProps({
  accounts: { type: Array, default: () => [] },
  messages: { type: Array, default: () => [] },
  loading: Boolean,
  emptyText: { type: String, default: "没有匹配的邮件" },
  busy: Boolean,
  draftsEnabled: Boolean,
  unread: { type: Number, default: null },
})
const emit = defineEmits(['compose', 'add-account', 'open-message', 'action', 'change-view', 'refresh', 'manage-accounts'])
const folders = [
  { id: 'inbox', title: '收件箱', icon: Message },
  { id: 'starred', title: '星标邮件', icon: Star },
  { id: 'sent', title: '已发送', icon: Position },
  { id: 'drafts', title: '草稿箱', icon: EditPen },
  { id: 'trash', title: '已删除', icon: Delete },
  { id: 'spam', title: '垃圾箱', icon: Warning },
]
const accountId = ref('')
const folderId = ref('inbox')
const query = ref('')
const selected = ref(null)
const checked = ref([])
const mobilePane = ref('list')
const current = computed(() => props.messages.find(m => m.id === selected.value))
const isAccount = m => !accountId.value || m.accountId === accountId.value
const unreadCount = computed(() => props.unread ?? props.messages.filter(m => isAccount(m) && m.folder === 'inbox' && m.unread).length)
const shown = computed(() => {
  const term = query.value.trim().toLowerCase()
  return props.messages.filter(m => {
    if (!isAccount(m)) return false
    const matchesFolder = folderId.value === 'starred' ? m.starred && !['trash','spam'].includes(m.folder) : m.folder === folderId.value
    return matchesFolder && (!term || [m.sender,m.subject,m.preview].some(value => String(value ?? '').toLowerCase().includes(term)))
  })
})
const groups = computed(() => {
  const groups = new Map()
  for (const msg of shown.value) {
    const key = msg.dateLabel || '邮件'
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push(msg)
  }
  return [...groups]
})
const folderTitle = computed(() => folders.find(f => f.id === folderId.value)?.title || '邮件')
const targetIds = computed(() => checked.value.length ? checked.value : (current.value ? [current.value.id] : []))
const allChecked = computed(() => shown.value.length > 0 && shown.value.every(m => checked.value.includes(m.id)))
watch(() => props.accounts, list => {
  if (accountId.value && !list.some(account => account.id === accountId.value)) accountId.value = ''
})
watch([accountId, folderId], ([id, folder]) => emit('change-view', { accountId: id, folder }))
watch([accountId, folderId, query], () => {
  checked.value = []
  selected.value = null
  mobilePane.value = 'list'
})
watch(shown, value => {
  const allowed = new Set(value.map(m => m.id))
  checked.value = checked.value.filter(id => allowed.has(id))
  if (selected.value && !allowed.has(selected.value)) {
    selected.value = null
    mobilePane.value = 'list'
  }
})
function pickAccount(id) {
  accountId.value = id
  folderId.value = 'inbox'
}
function open(msg) {
  selected.value = msg.id
  mobilePane.value = 'reader'
  emit('open-message', msg.id)
}
function action(type, ids = targetIds.value) {
  if (ids.length) emit('action', { type, ids: [...ids] })
}
function selectAll(event) {
  checked.value = event.target.checked ? shown.value.map(m => m.id) : []
}
</script>

<template>
  <section class="pxmail" :class="'pxmail--' + mobilePane" aria-label="邮件管理">
    <header class="mail-head">
      <div class="brand"><ElIcon><Message /></ElIcon><h1>邮件管理</h1></div>
      <ElInput v-model="query" clearable :prefix-icon="Search" aria-label="搜索邮件" placeholder="搜索已加载的发件人或主题" class="mail-search" />
      <ElButton :icon="Plus" class="mail-add" @click="emit('add-account')">添加邮箱</ElButton>
    </header>

    <div class="mail-body">
      <aside class="mail-folders" aria-label="文件夹与邮箱">
        <ElButton type="primary" :icon="EditPen" class="compose" @click="emit('compose', { accountId })">写信</ElButton>
        <nav class="sections" aria-label="邮件文件夹">
          <button v-for="folder in folders" :key="folder.id" type="button" :class="{ active: folderId === folder.id }"
            :aria-pressed="folderId === folder.id" @click="folderId = folder.id">
            <ElIcon><component :is="folder.icon" /></ElIcon><span>{{ folder.title }}</span>
            <small v-if="folder.id === 'inbox' && unreadCount">{{ unreadCount }}</small>
          </button>
        </nav>
        <section class="account-section" aria-label="我的邮箱">
          <div class="account-heading"><h2>我的邮箱</h2><button v-if="accounts.length" class="small-link" type="button" @click="emit('manage-accounts')">管理</button></div>
          <nav class="sections" aria-label="切换邮箱">
            <button type="button" :class="{ active: !accountId }" :aria-pressed="!accountId" @click="pickAccount('')">
              <ElIcon><Folder /></ElIcon><span>全部邮箱</span>
            </button>
            <button v-for="account in accounts" :key="account.id" type="button" :class="{ active: accountId === account.id }"
              :aria-pressed="accountId === account.id" :title="account.address" @click="pickAccount(account.id)">
              <ElIcon><Message /></ElIcon><span>{{ account.name || account.address }}</span>
            </button>
          </nav>
        </section>
      </aside>

      <section class="mail-list" aria-label="邮件列表">
        <header class="pane-head list-head">
          <input type="checkbox" aria-label="全选当前邮件" :checked="allChecked" :disabled="!shown.length || busy" @change="selectAll" />
          <h2>{{ folderTitle }}</h2><span class="count">{{ checked.length ? '已选 ' + checked.length : '共 ' + shown.length + ' 封' }}</span>
        <ElButton link type="primary" size="small" :disabled="loading || busy" @click="emit('refresh')">刷新</ElButton>
        </header>
        <div class="list-scroll">
          <div v-if="loading" class="list-empty" role="status">正在获取邮件…</div>
          <div v-else-if="!shown.length" class="list-empty">{{ emptyText }}</div>
          <section v-else v-for="[group, items] in groups" :key="group" class="mail-group">
            <h3>{{ group }}（{{ items.length }} 封）</h3>
            <div v-for="mail in items" :key="mail.id" class="mail-row" :class="{ selected: selected === mail.id, unread: mail.unread }">
              <input v-model="checked" type="checkbox" :value="mail.id" :aria-label="'选中 ' + mail.subject" />
              <button class="mail-row-main" type="button" :aria-pressed="selected === mail.id" @click="open(mail)">
                <div class="mail-byline">
                  <ElIcon class="message-icon"><Message /></ElIcon>
                  <span class="sender">{{ mail.sender }}</span>
                  <span v-if="typeof mail.unread === 'boolean'" class="mail-read-state">
                    <span v-if="mail.unread" class="mail-unread-dot" aria-hidden="true"></span>
                    {{ mail.unread ? '未读' : '已读' }}
                  </span>
                  <time>{{ mail.timeLabel }}</time>
                </div>
                <span class="subject">{{ mail.subject || '（无主题）' }}</span>
                <span class="preview">{{ mail.preview }}</span>
              </button>
            </div>
          </section>
          <slot name="list-footer" />
        </div>
      </section>

      <section class="mail-reader" aria-label="邮件阅读区">
        <div class="pane-head reader-head" role="toolbar" aria-label="邮件操作">
          <ElButton class="reader-back" :icon="ArrowLeft" size="small" @click="mobilePane = 'list'">返回</ElButton>
          <ElButton v-if="folderId !== 'trash'" :icon="Delete" size="small" :disabled="!targetIds.length || busy" @click="action('trash')">{{ folderId === 'drafts' ? '删除草稿' : '移到已删除' }}</ElButton>
          <ElButton v-if="folderId === 'trash'" size="small" :disabled="!targetIds.length || busy" @click="action('restore')">恢复到收件箱</ElButton>
          <ElButton :icon="RefreshLeft" size="small" v-if="folderId !== 'drafts'" :disabled="!current || !current.from || checked.length > 1 || busy || current.pending" @click="action('reply', [current.id])">回复</ElButton>
          <ElButton :icon="Promotion" size="small" v-if="folderId !== 'drafts'" :disabled="!current || checked.length > 1 || busy || current.pending" @click="action('forward', [current.id])">转发</ElButton>
          <ElButton :icon="Select" size="small" v-if="folderId !== 'drafts'" :disabled="!targetIds.length || busy" @click="action('read')">标为已读</ElButton>
          <ElButton v-if="['inbox', 'starred'].includes(folderId)" :icon="Star" size="small" :disabled="!targetIds.length || busy" @click="action(folderId === 'starred' || (!checked.length && current?.starred) ? 'unstar' : 'star')">{{ folderId === 'starred' || (!checked.length && current?.starred) ? '取消星标' : '标记星标' }}</ElButton>
          <ElButton v-if="folderId === 'drafts' && draftsEnabled" :icon="EditPen" size="small" :disabled="!current || busy" @click="action('edit-draft', [current.id])">编辑草稿</ElButton>
        </div>
        <article v-if="current" class="mail-article" aria-live="polite">
          <h2>{{ current.subject || '（无主题）' }}</h2>
          <dl>
            <dt>发件人</dt><dd>{{ current.sender }} <span v-if="current.from">&lt;{{ current.from }}&gt;</span></dd>
            <dt v-if="current.to">收件人</dt><dd v-if="current.to">{{ current.to }}</dd>
            <dt>时间</dt><dd>{{ current.fullDate || current.timeLabel }}</dd>
          </dl>
          <div class="mail-content"><slot name="body" :message="current">{{ current.body || current.preview }}</slot></div>
          <button v-for="file in current.attachments || []" :key="file.id" class="attachment" type="button"
            @click="emit('action', { type: 'attachment', ids: [current.id], attachmentId: file.id })"><ElIcon><Document /></ElIcon>{{ file.name }}</button>
        </article>
        <div v-else class="reader-empty"><ElIcon><Message /></ElIcon><strong>未选中任何邮件</strong><span>从左侧列表选择一封邮件查看详情</span></div>
      </section>
    </div>
  </section>
</template>

<style scoped>
.pxmail{--mail-surface:var(--pnkx-surface,#fff);--mail-bg:var(--pnkx-bg,#f5f8fc);--mail-soft:var(--pnkx-bg-soft,#eef4fb);--mail-border:var(--pnkx-border,#dfe7f0);--mail-line:var(--pnkx-border-soft,#edf2f7);--mail-main:var(--pnkx-text,#1f2937);--mail-muted:var(--pnkx-text-secondary,#667085);--mail-blue:var(--pnkx-primary,#2563eb);--mail-active:var(--pnkx-primary-soft,#dbeafe);--rail:clamp(164px,12.08%,232px);--mail-inset:16px;--mail-row-pad:8px;--mail-gap:16px;--mail-radius:var(--pnkx-radius-lg,12px);display:flex;flex-direction:column;min-height:460px;height:100%;color:var(--mail-main);background:var(--mail-bg);font-size:14px}
.mail-head{display:grid;grid-template-columns:var(--rail) minmax(0,500px) 1fr;gap:0;align-items:center;min-height:36px;margin-bottom:var(--mail-gap)}
.brand{display:flex;align-items:center;gap:8px;min-width:0}.brand h1{font-size:20px;line-height:1.3;margin:0;font-weight:650}.brand .el-icon{font-size:21px;color:var(--mail-blue)}
.mail-add{justify-self:end;margin-left:var(--mail-gap)}
.mail-body{display:grid;grid-template-columns:var(--rail) minmax(0,1fr) minmax(0,1.5fr);flex:1;min-height:0}
.mail-folders{margin:0;padding:0;padding-inline-end:var(--mail-gap);background:transparent;font:inherit;overflow:auto}
.compose{width:100%;margin:0 0 var(--mail-gap);height:36px}
.sections{display:grid;gap:3px}
.sections button{display:flex;align-items:center;text-align:left;gap:9px;min-height:30px;padding:5px 10px;color:var(--mail-muted);background:none;border:0;border-radius:8px;cursor:pointer;font:inherit;min-width:0}
.sections button:hover,.sections button.active{color:var(--mail-blue);background:var(--mail-active)}
.sections button span{overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.sections button small{margin-left:auto;font-weight:600}.sections .el-icon{flex:none}
.account-section{border-top:1px solid var(--mail-border);margin-top:12px;padding:9px 0}.account-heading{display:flex;align-items:center;justify-content:space-between;gap:4px}.small-link{padding:4px;border:0;background:none;color:var(--mail-blue);cursor:pointer;font:inherit;font-size:12px}.account-section h2{font-size:12px;font-weight:600;margin:3px 10px 7px;color:var(--mail-muted)}
.mail-list,.mail-reader{min-width:0;min-height:0;background:var(--mail-surface);border:1px solid var(--mail-border);display:flex;flex-direction:column;overflow:hidden}
.mail-list{border-radius:var(--mail-radius) 0 0 var(--mail-radius)}.mail-reader{border-left:0;border-radius:0 var(--mail-radius) var(--mail-radius) 0}
.pane-head{min-height:48px;display:flex;align-items:center;gap:9px;border-bottom:1px solid var(--mail-line);padding:0 var(--mail-inset);flex:none}
.pane-head h2{font-size:15px;margin:0}.count{margin-left:auto;color:var(--mail-muted);white-space:nowrap;font-size:12px}
.pane-head input,.mail-row input{accent-color:var(--mail-blue);width:15px;height:15px;margin:0;flex:none}
.reader-head{overflow-x:auto}.reader-head .el-button{margin:0;flex:none}.reader-back{display:none}
.list-scroll,.mail-article{overflow:auto;flex:1;min-height:0}.list-empty{padding:24px var(--mail-inset);color:var(--mail-muted)}
.mail-group h3{font-size:12px;font-weight:500;color:var(--mail-muted);margin:0;padding:8px var(--mail-inset) 4px}
.mail-row{position:relative;display:flex;align-items:flex-start;gap:12px;margin:3px calc(var(--mail-inset) - var(--mail-row-pad));padding:10px var(--mail-row-pad);min-height:74px;border-radius:var(--pnkx-radius-md,8px);box-sizing:border-box}
.mail-row:not(.selected)::after{content:"";position:absolute;bottom:0;inset-inline:var(--mail-row-pad);border-bottom:1px solid var(--mail-line);pointer-events:none}
.mail-row.unread{background:color-mix(in srgb,var(--mail-active) 72%,var(--mail-surface))}
.mail-row:not(.selected):hover{background:var(--mail-soft)}
.mail-row.unread:not(.selected):hover{background:var(--mail-active)}
.mail-row.selected{background:var(--mail-soft);box-shadow:inset 0 0 0 1px color-mix(in srgb,var(--mail-blue) 70%,var(--mail-active))}
.mail-row input{margin-top:2px}
.mail-row-main{display:grid;gap:4px;text-align:left;min-width:0;width:100%;border:0;background:none;padding:0;color:inherit;cursor:pointer;font:inherit}
.mail-byline{display:flex;min-width:0;align-items:center;gap:7px;font-size:13px}
.mail-byline time{flex:none;white-space:nowrap;color:var(--mail-muted);font-size:12px}
.mail-byline .message-icon{flex:none}
.mail-byline .sender{flex:1;min-width:0}
.mail-read-state{display:inline-flex;flex:none;align-items:center;gap:4px;padding:1px 6px;line-height:16px;border-radius:999px;white-space:nowrap;font-size:11px;color:var(--mail-muted);background:var(--pnkx-surface-muted,#f8fafc)}
.mail-row.unread .mail-read-state{color:var(--mail-blue);background:var(--mail-active);font-weight:700}
.mail-unread-dot{width:6px;height:6px;border-radius:50%;background:currentColor}
.sender,.subject,.preview{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.subject{font-size:13px}.preview{font-size:12px;color:var(--mail-muted)}
.message-icon{color:var(--mail-muted)}.unread .message-icon{color:var(--mail-blue)}.unread .sender,.unread .subject{font-weight:650}
.reader-empty{flex:1;display:grid;align-content:center;justify-items:center;gap:9px;padding:20px;color:var(--mail-muted);text-align:center}
.reader-empty .el-icon{font-size:108px;line-height:1;color:color-mix(in srgb,var(--mail-muted) 56%,var(--mail-surface))}
.reader-empty strong{font-size:15px;font-weight:500}.reader-empty span{font-size:12px}
.mail-article{padding:var(--mail-gap) var(--mail-inset);overflow-wrap:anywhere}.mail-article h2{font-size:20px;margin:0 0 15px}.mail-article dl{display:grid;grid-template-columns:auto minmax(0,1fr);gap:5px 10px;margin:0;padding-bottom:16px;border-bottom:1px solid var(--mail-line);font-size:13px}.mail-article dt,.mail-article dd span{color:var(--mail-muted)}.mail-article dd{margin:0}
.mail-content{padding:20px 0;line-height:1.7;white-space:pre-wrap}.attachment{display:inline-flex;gap:6px;align-items:center;color:var(--mail-blue);background:var(--mail-surface);border:1px solid var(--mail-border);border-radius:8px;padding:7px 10px;cursor:pointer}
button:focus-visible{outline:2px solid var(--mail-blue);outline-offset:-2px}
@media(max-width:1050px){.mail-body{grid-template-columns:var(--rail) minmax(0,1fr) minmax(0,1.15fr)}.pxmail{--rail:154px}}
@media(max-width:767.98px){.pxmail{--rail:127px;--mail-inset:12px;--mail-row-pad:6px;--mail-gap:12px}.mail-body{grid-template-columns:var(--rail) minmax(0,1fr)}.mail-head{grid-template-columns:var(--rail) minmax(0,1fr) auto}.brand h1{font-size:16px}.mail-search{min-width:0}.mail-reader{display:none;border:1px solid var(--mail-border);border-radius:var(--mail-radius)}.mail-list{border-radius:var(--mail-radius)}.pxmail--reader .mail-list,.pxmail--reader .mail-folders{display:none}.pxmail--reader .mail-reader{display:flex;grid-column:1/-1}.reader-back{display:inline-flex}.mail-row{gap:8px}}
@media(max-width:520px){.mail-head{grid-template-columns:minmax(0,1fr) auto;row-gap:8px}.mail-search{grid-column:1/-1;grid-row:2}}
</style>

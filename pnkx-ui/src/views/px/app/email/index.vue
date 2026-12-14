<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  ElAlert, ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElMessage,
  ElMessageBox, ElOption, ElSelect, ElSwitch,
} from 'element-plus'
import MailWorkspace from './MailWorkspace.vue'
import {
  getMailSetup, bindMailbox, unlinkMailbox, readMailbox, readMail, changeMail, mailAttachment,
  listDrafts, saveMailDraft, removeMailDraft, sendMail, setMailboxNotice,
} from '@/api/px/app/personalMail'

const route = useRoute()
const demo = import.meta.env.DEV && route.query.demo === '1'
const demoAccounts = [
  { id: 'work', name: '工作邮箱', address: 'work@example.test' },
  { id: 'life', name: '个人邮箱', address: 'life@example.test' },
]
const demoMessages = [
  { id: 'work:1', accountId: 'work', sender: '项目工作台', from: 'work@example.test', subject: '本周发布与验收安排', preview: '请查阅本周的发布及验收安排。', timeLabel: '10:41', dateLabel: '今天', folder: 'inbox', unread: true },
  { id: 'life:1', accountId: 'life', sender: '周末阅读组', from: 'life@example.test', subject: '本周推荐书单', preview: '周末书单已更新，可以在工作台查看。', timeLabel: '10:12', dateLabel: '今天', folder: 'inbox', unread: true },
  { id: 'work:2', accountId: 'work', sender: '测试通知', from: 'work@example.test', subject: '测试环境已就绪', preview: '新版可以开始在测试环境验收。', timeLabel: '昨天 16:20', dateLabel: '昨天', folder: 'inbox', starred: true },
]

const enabled = ref(false)
const setupDone = ref(demo)
const setupState = ref(demo ? 'ready' : 'checking')
const setupChecking = ref(false)
const settingsError = ref('')
const firstSetup = ref(false)
const loading = ref(false)
const busy = ref(false)
const accounts = ref(demo ? demoAccounts : [])
const providers = ref([])
const messages = ref(demo ? demoMessages : [])
const view = ref({ accountId: '', folder: 'inbox' })
const cursors = ref({})
const unreadByAccount = ref({})
const failed = ref([])
let request = 0
let activeDetailId = null
const markReadInFlight = new Set()
const hasMore = computed(() => Object.values(cursors.value).some(Boolean))
const unread = computed(() => {
  if (demo) return null
  const keys = activeAccounts().map(a => a.id)
  if (!keys.length || keys.some(id => unreadByAccount.value[id] == null)) return null
  return keys.reduce((n, id) => n + unreadByAccount.value[id], 0)
})
const showSettings = ref(false)
const showAccounts = ref(false)
const setupGuide = computed(() => {
  switch (setupState.value) {
    case 'migration_required':
      return {
        title: '邮箱数据尚未初始化',
        text: '请让管理员更新并启动后端，完成邮箱数据库迁移，再回到这里重新检查。现在无需输入邮箱地址或授权码。',
      }
    case 'key_required':
      return {
        title: '服务端尚未配置加密密钥',
        text: '请让管理员在服务端配置 PNKX_MAIL_KEY 并重启后端，用它加密邮箱授权码和本地草稿。密钥不要填在网页里。',
      }
    case 'checking':
      return { title: '正在检查邮箱服务', text: '正在确认后端配置，稍后即可继续。' }
    default:
      return {
        title: '暂时无法读取邮箱配置',
        text: '请确认 PNKX 后端已启动并为当前版本，然后重新检查。当前没有提交邮箱授权信息。',
      }
  }
})
const emptyText = computed(() => {
  if (demo || accounts.value.length) return '没有匹配的邮件'
  return enabled.value ? '还没有绑定邮箱' : '完成邮箱配置后即可查看邮件'
})
const accountBusy = ref(false)
const noticesAvailable = ref(false)
const noticeError = ref('')
const noticeBusy = ref(null)
const settings = ref({})
const showCompose = ref(false)
const composeBusy = ref(false)
const compose = ref({})
const sendBlocked = ref(false)
let sendOperation

function activeAccounts() {
  return accounts.value.filter(a => !view.value.accountId || a.id === view.value.accountId)
}
function displayAccount(id) {
  const a = accounts.value.find(a => a.id === id)
  return a?.name || a?.address || '邮箱'
}
function dateInfo(value) {
  if (!value) return { dateLabel: '日期未知', timeLabel: '', fullDate: '', sortTime: 0 }
  const date = new Date(value)
  const today = new Date()
  const yesterday = new Date(today)
  yesterday.setDate(today.getDate() - 1)
  const day = date.toLocaleDateString('zh-CN')
  const dateLabel = day === today.toLocaleDateString('zh-CN') ? '今天'
    : day === yesterday.toLocaleDateString('zh-CN') ? '昨天' : day
  return { dateLabel, timeLabel: date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' }),
    fullDate: date.toLocaleString('zh-CN'), sortTime: date.getTime() }
}
function fromRemote(account, folder, row) {
  return {
    ...row, ...dateInfo(row.date), id: account.id + ':' + folder + ':' + row.key, accountId: account.id,
    folder: folder === 'starred' ? 'inbox' : folder, remoteFolder: folder,
  }
}
function fromDraft(draft) {
  return {
    ...dateInfo(draft.date), id: 'draft:' + draft.id, draftId: draft.id, accountId: draft.accountId,
    folder: 'drafts', subject: draft.content.subject, sender: '本地草稿',
    to: draft.content.to, body: draft.content.body, preview: draft.content.body.slice(0, 100),
  }
}
function patchMessage(id, update) {
  messages.value = messages.value.map(m => m.id === id ? { ...m, ...update } : m)
}
async function setup({ prompt = false } = {}) {
  if (demo || setupChecking.value) return
  setupChecking.value = true
  try {
    const response = await getMailSetup()
    enabled.value = response.enabled === true
    setupState.value = enabled.value ? 'ready'
      : (['key_required', 'migration_required'].includes(response.status) ? response.status : 'key_required')
    accounts.value = response.accounts || []
    providers.value = response.providers || []
    noticesAvailable.value = response.notificationsAvailable === true
    if (view.value.accountId && !accounts.value.some(a => a.id === view.value.accountId)) view.value.accountId = ''
    await load()
  } catch {
    enabled.value = false
    setupState.value = 'unavailable'
    noticesAvailable.value = false
  } finally {
    setupDone.value = true
    setupChecking.value = false
    if (prompt && (!enabled.value || !accounts.value.length)) addAccount()
  }
}
async function retrySetup() {
  settingsError.value = ''
  await setup()
  if (enabled.value && showSettings.value) {
    if (accounts.value.length && firstSetup.value) showSettings.value = false
    else initSettings()
  }
}
async function load(more = false) {
  if (demo || !enabled.value) return
  const token = ++request
  const { folder, accountId } = view.value
  const targets = activeAccounts().filter(a => !more || cursors.value[a.id])
  loading.value = true
  failed.value = []
  if (!more) cursors.value = {}
  try {
    if (folder === 'drafts') {
      const rows = await listDrafts(accountId)
      if (token === request) messages.value = rows.map(fromDraft)
      return
    }
    const results = await Promise.allSettled(targets.map(a => readMailbox(a.id, folder, more ? cursors.value[a.id] : null)))
    if (token !== request) return
    const next = { ...cursors.value }
    const count = { ...unreadByAccount.value }
    const previous = new Map(messages.value.map(mail => [mail.id, mail]))
    const unique = more ? new Map(previous) : new Map()
    results.forEach((result, index) => {
      const account = targets[index]
      if (result.status === 'rejected') {
        failed.value.push(displayAccount(account.id))
        if (folder === 'inbox') delete count[account.id]
        return
      }
      const page = result.value
      next[account.id] = page.next
      if (folder === 'inbox') count[account.id] = page.unread
      for (const row of page.rows) {
        const mail = fromRemote(account, folder, row)
        if (!unique.has(mail.id)) {
          const cached = previous.get(mail.id)
          unique.set(mail.id, cached?.loaded
            ? { ...mail, loaded: true, body: cached.body, attachments: cached.attachments }
            : mail)
        }
      }
    })
    cursors.value = next
    unreadByAccount.value = count
    messages.value = [...unique.values()].sort((a, b) => b.sortTime - a.sortTime)
  } catch {
    if (token === request) failed.value = ['草稿箱']
  } finally {
    if (token === request) loading.value = false
  }
}
function selectView(next) {
  if (demo) return
  activeDetailId = null
  view.value = next
  messages.value = []
  void load()
}
function refresh() {
  if (!setupDone.value || !enabled.value) return setup()
  return load()
}
async function openMessage(id) {
  if (demo) return
  const chosen = messages.value.find(m => m.id === id)
  if (!chosen || chosen.draftId) return
  activeDetailId = id
  if (chosen.loaded) {
    if (chosen.unread) await markRead(chosen)
    return
  }
  if (chosen.pending) return
  patchMessage(id, { pending: true, detailError: false })
  try {
    const detail = await readMail(chosen)
    patchMessage(id, { ...detail.row, body: detail.body, attachments: detail.attachments, loaded: true, pending: false })
    if (activeDetailId === id && detail.row.unread) await markRead(chosen)
  } catch {
    patchMessage(id, { pending: false, detailError: true })
  }
}
async function markRead(message) {
  if (markReadInFlight.has(message.id)) return
  markReadInFlight.add(message.id)
  patchMessage(message.id, { markReadError: false })
  try {
    await changeMail(message, 'read', { silentError: true })
    const current = messages.value.find(m => m.id === message.id)
    if (!current?.unread) return
    patchMessage(message.id, { unread: false })
    if (['inbox', 'starred'].includes(message.remoteFolder) && unreadByAccount.value[message.accountId] != null) {
      unreadByAccount.value[message.accountId] = Math.max(0, unreadByAccount.value[message.accountId] - 1)
    }
  } catch {
    patchMessage(message.id, { markReadError: true })
  } finally {
    markReadInFlight.delete(message.id)
  }
}
function initSettings(existing) {
  settings.value = {
    id: existing?.id, provider: existing?.provider || providers.value[0]?.id,
    address: existing?.address || '', label: existing?.name || '', authorizationCode: '',
  }
  settingsError.value = ''
}
function addAccount(existing) {
  if (demo) {
    ElMessage.info('演示预览不绑定邮箱，请打开正式入口。')
    return
  }
  firstSetup.value = !enabled.value || (!existing && !accounts.value.length)
  initSettings(existing)
  showSettings.value = true
}
async function submitAccount() {
  if (accountBusy.value || setupChecking.value || !enabled.value) return
  settingsError.value = ''
  if (!settings.value.provider || !settings.value.address.trim() || !settings.value.authorizationCode.trim()) {
    settingsError.value = '请选择服务商，并填写邮箱地址和客户端授权码。'
    return
  }
  accountBusy.value = true
  try {
    await bindMailbox(settings.value)
    showSettings.value = false
    ElMessage.success('邮箱授权验证通过，已保存。')
    await setup()
  } catch (error) {
    settingsError.value = error?.message || '暂时无法验证授权。请检查邮箱设置后重试。'
  } finally {
    settings.value.authorizationCode = ''
    accountBusy.value = false
  }
}
async function toggleMailboxNotice(account, next) {
  if (!noticesAvailable.value || noticeBusy.value) return
  noticeBusy.value = account.id
  noticeError.value = ''
  try {
    const result = await setMailboxNotice(account.id, next)
    accounts.value = accounts.value.map(row => row.id === account.id
      ? { ...row, notificationsEnabled: result.enabled } : row)
    ElMessage.success(result.enabled ? '已开启新邮件站内信提醒' : '已关闭新邮件站内信提醒')
  } catch (error) {
    noticeError.value = error?.message || '无法保存提醒设置，请重试。'
  } finally {
    noticeBusy.value = null
  }
}
async function unlink(account) {
  if (accountBusy.value) return
  if (!await confirm('解除后会清除本应用保存的授权和该邮箱的本地草稿，不会删除服务商上的邮件。', '解除邮箱绑定')) return
  accountBusy.value = true
  try {
    await unlinkMailbox(account.id)
    showAccounts.value = false
    ElMessage.success('已解除绑定')
    await setup()
  } catch { /* error shown by request layer */ }
  finally { accountBusy.value = false }
}
function openComposer(accountId, content = {}, draftId = null) {
  if (demo) return ElMessage.info('当前为演示，不发送或修改真实邮件。')
  if (!accounts.value.length) return addAccount()
  compose.value = {
    accountId: accountId || accounts.value[0].id, draftId,
    to: content.to || '', subject: content.subject || '', body: content.body || '',
  }
  sendOperation = null
  sendBlocked.value = false
  showCompose.value = true
}
function composerContent() {
  const { to, subject, body } = compose.value
  return { to, subject, body }
}
async function saveDraft() {
  if (composeBusy.value) return
  composeBusy.value = true
  try {
    const draft = await saveMailDraft({ id: compose.value.draftId, accountId: compose.value.accountId, content: composerContent() })
    compose.value.draftId = draft.id
    ElMessage.success('草稿已保存到 PNKX')
    if (view.value.folder === 'drafts') await load()
  } catch { /* error shown by request layer */ }
  finally { composeBusy.value = false }
}
function uuid() {
  return '10000000-1000-4000-8000-100000000000'.replace(/[018]/g,
    c => (Number(c) ^ (crypto.getRandomValues(new Uint8Array(1))[0] & (15 >> (Number(c) / 4)))).toString(16))
}
async function submitSend() {
  if (composeBusy.value || sendBlocked.value) return
  if (!compose.value.to.trim()) return ElMessage.warning('请填写收件人地址')
  if (!compose.value.subject.trim() && !compose.value.body.trim()) return ElMessage.warning('请填写主题或正文')
  if (!await confirm('确认从 ' + displayAccount(compose.value.accountId) + ' 发出这封邮件？', '确认发送')) return
  composeBusy.value = true
  sendOperation ||= uuid()
  try {
    const result = await sendMail({ requestId: sendOperation, accountId: compose.value.accountId, content: composerContent() })
    if (result.status === 'auth_failed') {
      sendOperation = null
      ElMessage.error('SMTP 授权失败，请更新邮箱授权后再试')
      return
    }
    if (!['sent', 'sent_unfiled'].includes(result.status)) {
      sendBlocked.value = true
      return
    }
    showCompose.value = false
    ElMessage[result.status === 'sent' ? 'success' : 'warning'](result.status === 'sent'
      ? '邮箱服务器已接受邮件' : '邮箱服务器已接受邮件，但未能确认已发送副本，请勿重发')
    if (compose.value.draftId) {
      try { await removeMailDraft(compose.value.draftId) } catch { ElMessage.warning('邮件已发出，原草稿未清除') }
    }
    if (['sent', 'drafts'].includes(view.value.folder)) await load()
  } catch {
    sendBlocked.value = true
  } finally {
    composeBusy.value = false
  }
}
async function unlockSend() {
  if (!await confirm('只有确认服务商没有接受原邮件时才重试，否则收件人可能收到重复邮件。', '已确认原邮件未发出')) return
  sendOperation = null
  sendBlocked.value = false
}
async function confirm(message, title) {
  try {
    await ElMessageBox.confirm(message, title, { confirmButtonText: '确认', cancelButtonText: '取消', type: 'warning' })
    return true
  } catch { return false }
}
async function action({ type, ids, attachmentId }) {
  if (demo) return ElMessage.info('当前为演示，不发送或修改真实邮件。')
  if (busy.value) return
  const found = ids.map(id => messages.value.find(m => m.id === id)).filter(Boolean)
  if (!found.length) return
  const first = found[0]
  if (type === 'edit-draft') return openComposer(first.accountId, first, first.draftId)
  if (type === 'reply' || type === 'forward') {
    if (!first.loaded) return ElMessage.warning('请先加载邮件正文')
    const reply = type === 'reply'
    return openComposer(first.accountId, {
      to: reply ? first.from : '',
      subject: (reply ? 'Re: ' : 'Fwd: ') + first.subject.slice(0, 180),
      body: '\n\n--- 原邮件 ---\n发件人：' + first.from + '\n' + first.body.slice(0, 55_000),
    })
  }
  if (type === 'attachment') {
    const filename = first.attachments?.find(a => a.id === attachmentId)?.name
    if (!filename) return
    try {
      const url = URL.createObjectURL(await mailAttachment(first, attachmentId))
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = filename
      anchor.click()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    } catch (error) { ElMessage.error(error.message || '附件下载失败') }
    return
  }
  if (found.length > 20) return ElMessage.warning('每次最多操作 20 封，请减少选中的邮件')
  if (type === 'trash' && !await confirm(first.draftId ? '删除选中的本地草稿？' : '将选中的邮件移到服务商的已删除文件夹？', '确认删除')) return
  busy.value = true
  let failures = 0
  const changed = new Set()
  try {
    for (const message of found) {
      try {
        if (message.draftId && type === 'trash') await removeMailDraft(message.draftId)
        else await changeMail(message, type)
        changed.add(message.id)
        if (message.unread && ['trash', 'read'].includes(type) && ['inbox', 'starred'].includes(message.remoteFolder)
              && unreadByAccount.value[message.accountId] != null) {
          unreadByAccount.value[message.accountId] = Math.max(0, unreadByAccount.value[message.accountId] - 1)
        }
      } catch { failures++ }
    }
    messages.value = messages.value.flatMap(m => {
      if (!changed.has(m.id)) return [m]
      if (type === 'trash' || type === 'restore' || (type === 'unstar' && view.value.folder === 'starred')) return []
      if (type === 'read') return [{ ...m, unread: false }]
      return [{ ...m, starred: type === 'star' }]
    })
    if (failures) ElMessage.warning((found.length - failures) + ' 封处理成功，' + failures + ' 封未完成')
  } finally { busy.value = false }
}

onMounted(() => setup({ prompt: true }))
</script>

<template>
  <div class="app-container personal-mail-page">
    <p v-if="demo" class="personal-mail-status">演示预览 · 当前未连接真实邮箱</p>
    <ElAlert v-if="failed.length" class="personal-mail-notice" type="warning" :closable="false" :title="'暂时无法加载：' + failed.join('、') + '。其他邮箱仍可查看。'" />
    <MailWorkspace :accounts="accounts" :messages="messages" :loading="loading || !setupDone" :busy="busy"
      :unread="unread" :drafts-enabled="!demo && enabled" :empty-text="emptyText"
      @add-account="addAccount()" @manage-accounts="noticeError = ''; showAccounts = true"
      @compose="openComposer($event.accountId)" @change-view="selectView" @refresh="refresh"
      @open-message="openMessage" @action="action">
      <template #list-footer>
        <div v-if="!demo && setupDone && !accounts.length && !showSettings" class="mail-list-footer">
          <ElButton link type="primary" @click="addAccount()">开始配置邮箱</ElButton>
        </div>
        <div v-if="hasMore" class="mail-list-footer"><ElButton link type="primary" :disabled="loading" @click="load(true)">加载更早的邮件</ElButton></div>
      </template>
      <template #body="{ message }">
        <span v-if="message.pending">正在读取邮件…</span>
        <template v-else-if="message.detailError">
          正文暂时无法读取。<span v-if="message.unread">此邮件仍为未读。</span>
          <ElButton link type="primary" @click="openMessage(message.id)">重试读取</ElButton>
        </template>
        <template v-else>
          <div v-if="message.markReadError && message.unread" class="mail-read-notice">
            正文已打开，但邮箱服务商尚未同步已读状态。
            <ElButton link type="primary" @click="markRead(message)">重试标为已读</ElButton>
          </div>
          {{ message.body || message.preview }}
        </template>
      </template>
    </MailWorkspace>
    <ElDialog v-model="showAccounts" title="管理邮箱" width="min(620px, 94vw)" append-to-body>
      <p class="mail-setup-intro">{{ noticesAvailable ? '开启后，新收到且仍未读的邮件会发到 PNKX 提醒中心，不会补发旧邮件，也不会复制正文。' : '新邮件站内信尚未启用，暂不影响正常收发邮件。' }}</p>
      <ElAlert v-if="noticeError" type="warning" :title="noticeError" :closable="false" />
      <ul class="mail-account-list">
        <li v-for="a in accounts" :key="a.id">
          <div class="mail-account-row">
            <span>{{ a.name || a.address }}<small v-if="a.name">{{ a.address }}</small></span>
            <ElButton link type="primary" :disabled="accountBusy || !!noticeBusy" @click="showAccounts = false; addAccount(a)">更新授权</ElButton>
            <ElButton link type="danger" :disabled="accountBusy || !!noticeBusy" @click="unlink(a)">解除绑定</ElButton>
          </div>
          <div v-if="noticesAvailable" class="mail-notice-setting">
            <span>新邮件站内信</span>
            <ElSwitch :model-value="!!a.notificationsEnabled" :loading="noticeBusy === a.id"
              :disabled="accountBusy || !!noticeBusy" :aria-label="(a.name || a.address) + '的新邮件站内信'"
              @update:model-value="toggleMailboxNotice(a, $event)" />
          </div>
        </li>
      </ul>
    </ElDialog>
    <ElDialog v-model="showSettings" :title="firstSetup ? '邮箱首次配置' : settings.id ? '更新邮箱授权' : '添加邮箱'"
      width="min(500px, 94vw)" append-to-body :close-on-click-modal="false"
      :show-close="!accountBusy" :close-on-press-escape="!accountBusy"
      @closed="settings.authorizationCode = ''; settingsError = ''">
      <section v-if="!enabled || setupChecking" class="mail-setup-state" role="status">
        <strong>{{ setupChecking ? '正在检查邮箱服务' : setupGuide.title }}</strong>
        <p>{{ setupChecking ? '检查通过后即可继续绑定邮箱。' : setupGuide.text }}</p>
      </section>
      <template v-else>
      <p v-if="firstSetup" class="mail-setup-intro">先绑定一个邮箱。绑定后可以在左侧「我的邮箱」切换账号，也可以随时添加其他邮箱。</p>
      <ElForm label-position="top" :disabled="accountBusy" @submit.prevent>
        <ElFormItem label="邮箱服务商">
          <ElSelect v-model="settings.provider" :disabled="!!settings.id">
            <ElOption v-for="provider in providers" :key="provider.id" :value="provider.id" :label="provider.label" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="邮箱地址"><ElInput v-model.trim="settings.address" :disabled="!!settings.id" autocomplete="off" maxlength="254" /></ElFormItem>
        <ElFormItem label="显示名称（可选）"><ElInput v-model.trim="settings.label" maxlength="80" /></ElFormItem>
        <ElFormItem label="客户端授权码">
          <ElInput v-model="settings.authorizationCode" type="password" show-password autocomplete="new-password" maxlength="128" />
        </ElFormItem>
        <p class="mail-setup-intro">先在邮箱服务商设置中开启 IMAP/SMTP，生成客户端授权码。验证连接不会发送邮件，请勿填写邮箱登录密码。</p>
        <ElAlert v-if="settingsError" type="warning" :title="settingsError" :closable="false" />
      </ElForm>
      </template>
      <template #footer>
        <ElButton :disabled="accountBusy" @click="showSettings = false">{{ firstSetup ? '稍后配置' : '取消' }}</ElButton>
        <ElButton v-if="!enabled || setupChecking" type="primary" :loading="setupChecking" @click="retrySetup">重新检查</ElButton>
        <ElButton v-else type="primary" :loading="accountBusy" @click="submitAccount">验证并保存</ElButton>
      </template>
    </ElDialog>
    <ElDialog v-model="showCompose" :title="compose.draftId ? '编辑草稿' : '写信'" width="min(660px, 94vw)" append-to-body
      :close-on-click-modal="false" :show-close="!composeBusy" :close-on-press-escape="!composeBusy">
      <ElForm label-position="top" :disabled="composeBusy" @submit.prevent>
        <ElFormItem label="发件邮箱">
          <ElSelect v-model="compose.accountId" :disabled="!!compose.draftId || sendBlocked">
            <ElOption v-for="a in accounts" :key="a.id" :value="a.id" :label="a.name ? a.name + ' · ' + a.address : a.address" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="收件人"><ElInput v-model.trim="compose.to" placeholder="多个地址以逗号分隔" maxlength="2600" /></ElFormItem>
        <ElFormItem label="主题"><ElInput v-model="compose.subject" maxlength="200" /></ElFormItem>
        <ElFormItem label="正文"><ElInput v-model="compose.body" type="textarea" :rows="8" maxlength="60000" /></ElFormItem>
      </ElForm>
      <ElAlert v-if="sendBlocked" type="warning" :closable="false" title="发送结果未知，请先到邮箱服务商确认。为避免重复发送，当前不会自动重试。" />
      <template #footer>
        <ElButton v-if="sendBlocked" link :disabled="composeBusy" @click="unlockSend">已核实未发送</ElButton>
        <ElButton :loading="composeBusy" @click="saveDraft">保存草稿</ElButton>
        <ElButton type="primary" :loading="composeBusy" :disabled="sendBlocked" @click="submitSend">发送</ElButton>
      </template>
    </ElDialog>
  </div>
</template>

<style scoped>
.personal-mail-page { display: flex; flex: 1; min-height: 0; flex-direction: column; min-width: 0; }
.personal-mail-page :deep(.pxmail) { flex: 1; height: auto; min-height: 0; }
.personal-mail-status { margin: 0 0 8px; line-height: 1.5; color: var(--pnkx-text-secondary); font-size: 12px; }
.personal-mail-notice { flex: none; margin-bottom: 12px; }
.mail-read-notice { margin-bottom: 12px; color: var(--pnkx-text-secondary); white-space: normal; }
.mail-list-footer { padding: 8px 16px; }
.mail-setup-state { padding: 16px; border-radius: var(--pnkx-radius-md); background: var(--pnkx-bg-soft); color: var(--pnkx-text); }
.mail-setup-state p, .mail-setup-intro { margin: 8px 0 0; color: var(--pnkx-text-secondary); line-height: 1.65; }
.mail-setup-intro { margin: 0 0 16px; }
.mail-account-list { padding: 0; margin: 0; list-style: none; }
.mail-account-list li { padding: 12px 0; border-bottom: 1px solid var(--pnkx-border-soft); }
.mail-account-row, .mail-notice-setting { display: flex; gap: 8px; align-items: center; }
.mail-notice-setting { margin-top: 6px; color: var(--pnkx-text-secondary); }
.mail-account-list span { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.mail-account-list small { display: block; color: var(--pnkx-text-secondary); }
</style>

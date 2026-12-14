import request from '@/utils/request'

// Private reads use POST so even older PWA workers cannot cache mailbox data.
const base = '/myapp/mail'
const path = id => base + '/accounts/' + encodeURIComponent(id)
const row = mail => path(mail.accountId) + '/messages/' + encodeURIComponent(mail.key)
const data = promise => promise.then(res => res.data)

export const getMailSetup = () => data(request({ url: base + '/setup', method: 'post', silentError: true }))
export const bindMailbox = form => data(request({ url: base + '/accounts', method: 'post', data: form, silentError: true }))
export const setMailboxNotice = (id, enabled) => data(request({
  url: path(id) + '/notification-preference', method: 'post', data: { enabled }, silentError: true,
}))
export const unlinkMailbox = id => request({ url: path(id), method: 'delete' })
export const readMailbox = (id, folder, before) => data(request({
  url: path(id) + '/messages/query', method: 'post', params: { folder, before },
}))
export const readMail = mail => data(request({ url: row(mail) + '/read', method: 'post', silentError: true, params: { folder: mail.remoteFolder } }))
export const changeMail = (mail, type, { silentError = false } = {}) => request({
  url: row(mail) + '/action', method: 'post', silentError, data: { folder: mail.remoteFolder, type },
})
export const mailAttachment = async (mail, id) => {
  const blob = await request({
    url: row(mail) + '/attachments/' + encodeURIComponent(id),
    method: 'post', params: { folder: mail.remoteFolder }, responseType: 'blob',
  })
  if (blob.type !== 'application/octet-stream') {
    let error
    try { error = JSON.parse(await blob.text()) } catch { /* unexpected response */ }
    throw new Error(error?.msg || '附件下载失败')
  }
  return blob
}
export const listDrafts = accountId => data(request({ url: base + '/drafts/query', method: 'post', params: { accountId } }))
export const saveMailDraft = form => data(request({ url: base + '/drafts', method: 'post', data: form }))
export const removeMailDraft = id => request({ url: base + '/drafts/' + encodeURIComponent(id), method: 'delete' })
export const sendMail = form => data(request({ url: base + '/send', method: 'post', data: form, timeout: 45000 }))

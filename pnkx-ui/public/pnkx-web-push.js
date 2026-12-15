/* Imported by the existing PWA service worker. Handles desktop & mobile Web Push notifications. */
const pnkxReminderPath = '/m/reminder'
const pnkxFocusPaths = new Set(['/m/reminder', '/mytool/reminder'])

function pnkxClipText(value, maxChars) {
    if (typeof value !== 'string') return ''
    const normalized = value.replace(/\s+/g, ' ').trim()
    if (!normalized) return ''
    return normalized.length <= maxChars ? normalized : normalized.slice(0, maxChars - 1) + '…'
}

self.addEventListener('push', event => {
    let payload
    try { payload = event.data?.json() } catch { return }
    if (!payload || !['test', 'reminder'].includes(payload.kind)) return
    const test = payload.kind === 'test'
    const title = test ? 'PNKX 测试通知' : (pnkxClipText(payload.title, 80) || 'PNKX 提醒')
    const body = test
        ? '看到这条消息，说明本机网页推送已接通。'
        : (pnkxClipText(payload.body, 200) || '你有一条新的提醒，打开 PNKX 查看。')
    event.waitUntil(self.registration.showNotification(title, {
        body,
        icon: '/pwa-192.png',
        tag: typeof payload.tag === 'string' ? payload.tag.slice(0, 40) : 'pnkx-reminder',
        data: { kind: payload.kind }
    }))
})

self.addEventListener('notificationclick', event => {
    event.notification.close()
    const target = new URL(pnkxReminderPath, self.location.origin).href
    event.waitUntil((async () => {
        const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
        const existing = windows.find(client => {
            try {
                const parsed = new URL(client.url)
                return parsed.origin === self.location.origin && pnkxFocusPaths.has(parsed.pathname)
            } catch {
                return false
            }
        })
        if (existing) return existing.focus()
        return self.clients.openWindow(target)
    })())
})

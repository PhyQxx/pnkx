/* Imported by the existing PWA service worker. Never include account or reminder details here. */
const pnkxReminderPath = '/m/reminder'
self.addEventListener('push', event => {
    let payload
    try { payload = event.data?.json() } catch { return }
    if (!payload || !['test', 'reminder'].includes(payload.kind)) return
    const test = payload.kind === 'test'
    event.waitUntil(self.registration.showNotification(test ? 'PNKX 测试通知' : 'PNKX 提醒', {
        body: test ? '看到这条消息，说明本机网页推送已接通。' : '你有一条新的提醒，打开 PNKX 查看。',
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
        const existing = windows.find(client => client.url === target)
        if (existing) return existing.focus()
        return self.clients.openWindow(target)
    })())
})

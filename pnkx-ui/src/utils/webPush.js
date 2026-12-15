export function supportsWebPush() {
    return window.isSecureContext && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window
}

export function decodeVapid(key) {
    const base = key.replace(/-/g, '+').replace(/_/g, '/')
    return Uint8Array.from(atob(base.padEnd(Math.ceil(base.length / 4) * 4, '=')), c => c.charCodeAt(0))
}

export async function getPushManager() {
    let registration = await navigator.serviceWorker.getRegistration()
    if (!registration?.active && import.meta.env.DEV &&
        ['localhost', '127.0.0.1', '[::1]'].includes(window.location.hostname)) {
        // Keep the development push worker outside the scope of application pages.
        registration = await navigator.serviceWorker.register('/pnkx-web-push.js', {
            scope: '/__pnkx_dev_push__/'
        })
        for (let i = 0; i < 50 && registration.active?.state !== 'activated'; i++) {
            await new Promise(resolve => setTimeout(resolve, 100))
        }
        if (registration.active?.state !== 'activated') {
            throw new Error('本机推送组件启动超时，请刷新后重试。')
        }
    }
    if (!registration?.active || !registration.pushManager) {
        throw new Error('网页推送组件还没准备好，请刷新页面后重试（开发模式需使用构建后的站点）。')
    }
    return registration.pushManager
}

export async function getOrSubscribe(manager, publicKey) {
    const key = decodeVapid(publicKey)
    let sub = await manager.getSubscription()
    if (sub) {
        const current = sub.options?.applicationServerKey
        if (current && Array.from(new Uint8Array(current)).join(',') !== Array.from(key).join(',')) {
            if (!(await sub.unsubscribe())) throw new Error('旧订阅未能更新，请关闭本机网页推送后重试。')
            sub = null
        }
    }
    return sub || manager.subscribe({ userVisibleOnly: true, applicationServerKey: key })
}

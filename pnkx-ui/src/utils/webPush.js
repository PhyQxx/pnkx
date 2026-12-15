export function supportsWebPush() {
    return window.isSecureContext && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window
}

export function decodeVapid(key) {
    const base = key.replace(/-/g, '+').replace(/_/g, '/')
    return Uint8Array.from(atob(base.padEnd(Math.ceil(base.length / 4) * 4, '=')), c => c.charCodeAt(0))
}

export async function getPushManager() {
    const registration = await navigator.serviceWorker.getRegistration()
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

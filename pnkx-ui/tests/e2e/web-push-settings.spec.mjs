import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs, clearForceMode } from './helpers/mock.mjs'

test.beforeEach(skipUnlessProject('mobile'))

test('网页推送本机授权、连接、测试、关闭，与其他偏好独立', async ({ page }) => {
    await loginAs(page, 'test-token-rc')
    await clearForceMode(page)
    const key = Buffer.concat([Buffer.from([4]), Buffer.alloc(64,1)]).toString('base64url')
    const endpoint = 'https://web.push.apple.com/test-only'
    let serverSubscribed = false
    let tested = false
    await page.addInitScript(({endpoint}) => {
        let current = null, permission = 'default'
        Object.defineProperty(window, 'PushManager', { configurable: true, value: function () {} })
        Object.defineProperty(window, 'Notification', { configurable: true, value: {
            get permission() { return permission },
            async requestPermission() { return (permission = 'granted') }
        } })
        Object.defineProperty(navigator.serviceWorker, 'getRegistration', { configurable: true, value: async () => ({
            active: true,
            pushManager: {
                getSubscription: async () => current,
                async subscribe() {
                    return (current = {
                        endpoint,
                        toJSON: () => ({keys: {p256dh: 'client-public-key', auth: 'client-token'}}),
                        async unsubscribe() { current = null; return true }
                    })
                }
            }
        }) })
    }, {endpoint})
    await page.route('**/dev-api/reminder/web-push/**', async route => {
        const action = new URL(route.request().url()).pathname.split('/').at(-1)
        let data
        if (action === 'config') data = { enabled: true, publicKey: key }
        else {
            expect(route.request().postDataJSON().endpoint).toBe(endpoint)
            if (action === 'subscribe') serverSubscribed = true
            if (action === 'unsubscribe') serverSubscribed = false
            if (action === 'status') data = { registered: serverSubscribed }
            if (action === 'test') { expect(serverSubscribed).toBe(true); tested = true }
        }
        return route.fulfill({json: {code: 200, data}})
    })
    await page.goto('/m/reminder/settings')
    await expect(page.getByText('原生 App 推送', {exact: true})).toBeVisible()
    await expect(page.getByText('此设备尚未连接。', {exact:true})).toBeVisible()
    await page.getByRole('button', {name:'授权并启用'}).click()
    await expect(page.getByText('已连接此设备。锁屏后可接收新的生活提醒。')).toBeVisible()
    await page.getByRole('button', {name:'发送测试通知'}).click()
    await expect.poll(() => tested).toBe(true)
    await page.getByRole('button', {name:'关闭本机推送'}).click()
    await expect(page.getByText('此设备尚未连接。', {exact:true})).toBeVisible()
    expect(serverSubscribed).toBe(false)
    await expect(page.getByRole('button',{name:'保存设置'})).toBeVisible()
})

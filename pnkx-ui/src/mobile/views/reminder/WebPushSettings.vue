<template>
    <div class="web-push-setting">
        <div class="pref-title">本机网页锁屏通知</div>
        <p class="push-status" aria-live="polite">{{ status }}</p>
        <p class="push-hint">iPhone 请先通过 Safari「添加到主屏幕」，从桌面图标打开 PNKX，再点授权。锁屏通知不显示提醒正文。</p>
        <div class="push-actions">
            <van-button v-if="!connected" size="small" type="primary" plain :disabled="!canEnable" :loading="busy" @click="enable">
                授权并启用
            </van-button>
            <van-button v-if="connected" size="small" type="primary" plain :disabled="busy" @click="sendTest">
                发送测试通知
            </van-button>
            <van-button v-if="localEndpoint" size="small" :disabled="busy" @click="disable">关闭本机推送</van-button>
            <van-button size="small" :disabled="busy" @click="refresh">刷新状态</van-button>
        </div>
    </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { webPushConfig, webPushStatus, webPushSubscribe, webPushTest, webPushUnsubscribe } from '@/api/px/life/webPush'
import { getOrSubscribe, getPushManager, supportsWebPush } from '@/mobile/utils/webPush'
import { mError, mSuccess } from '@/mobile/utils/ui'

const busy = ref(false)
const capability = ref(false)
const configured = ref(false)
const publicKey = ref('')
const manager = ref(null)
const connected = ref(false)
const localEndpoint = ref('')
const permission = ref('default')
const loaded = ref(false)
const problem = ref('')
const status = computed(() => {
    if (problem.value) return problem.value
    if (!loaded.value) return '正在检查此设备…'
    if (!capability.value) return '当前环境不支持网页推送。请使用 HTTPS 并从主屏幕打开。'
    if (!configured.value) return '服务端尚未启用网页推送。'
    if (!manager.value) return '推送组件未就绪，请重新打开 PNKX 后刷新状态。'
    if (permission.value === 'denied') return '系统已禁止通知，请在设备设置中允许后再试。'
    return connected.value ? '已连接此设备。锁屏后可接收新的生活提醒。' : '此设备尚未连接。'
})
const canEnable = computed(() => loaded.value && configured.value && !!manager.value && permission.value !== 'denied' && !busy.value)

async function inspect() {
    loaded.value = false
    permission.value = capability.value ? Notification.permission : 'default'
    connected.value = false
    configured.value = false
    manager.value = null
    problem.value = ''
    localEndpoint.value = ''
    capability.value = supportsWebPush()
    permission.value = capability.value ? Notification.permission : 'default'
    if (!capability.value) { loaded.value = true; return }
    try {
        const data = (await webPushConfig()).data || {}
        configured.value = !!data.enabled
        publicKey.value = data.publicKey || ''
        if (!configured.value) return
        manager.value = await getPushManager().catch(() => null)
        const sub = await manager.value?.getSubscription()
        if (sub) {
            localEndpoint.value = sub.endpoint
            const r = await webPushStatus(sub.endpoint)
            connected.value = permission.value === 'granted' && !!r.data?.registered
        }
    } catch {
        problem.value = '暂时无法查询推送状态，可以刷新重试。'
    } finally { loaded.value = true }
}

function refresh() { if (!busy.value) return inspect() }
onMounted(refresh)

async function enable() {
    if (!canEnable.value) return
    busy.value = true
    let current
    try {
        // Keep the system permission call inside this user gesture (particularly on iOS).
        permission.value = Notification.permission === 'granted' ? 'granted' : await Notification.requestPermission()
        if (permission.value !== 'granted') return
        current = await getOrSubscribe(manager.value, publicKey.value)
        const json = current.toJSON()
        await webPushSubscribe({ endpoint: current.endpoint, p256dh: json.keys?.p256dh, auth: json.keys?.auth })
        mSuccess('已连接此设备')
    } catch (e) {
        mError(e?.message || '开启推送失败')
    } finally {
        await inspect()
        busy.value = false
    }
}

async function disable() {
    if (busy.value) return
    busy.value = true
    try {
        const sub = await manager.value?.getSubscription()
        if (!sub) return
        const removed = await sub.unsubscribe()
        if (!removed) throw new Error('浏览器未能关闭推送，请重试')
        await webPushUnsubscribe(sub.endpoint)
        mSuccess('已关闭本机推送')
    } catch (e) {
        mError(e?.message || '关闭推送失败')
    } finally {
        await inspect()
        busy.value = false
    }
}

async function sendTest() {
    if (!connected.value || busy.value) return
    busy.value = true
    try {
        await webPushTest(localEndpoint.value)
        mSuccess('推送服务已接收，请在通知中心或锁屏查看')
    } catch (e) {
        mError(e?.message || '测试通知发送失败')
        await inspect()
    } finally { busy.value = false }
}
</script>

<style scoped>
.web-push-setting { padding: 14px 16px; border-top: 1px solid var(--van-border-color); }
.pref-title { font-weight: 600; }
.push-status, .push-hint { color: var(--van-text-color-2); font-size: 13px; line-height: 1.5; margin: 5px 0 10px; }
.push-actions { display: flex; gap: 8px; flex-wrap: wrap; }
</style>

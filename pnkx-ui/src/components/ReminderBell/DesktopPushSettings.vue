<template>
    <div class="desktop-push-setting" :class="{ 'is-compact': compact }">
        <div class="push-header">
            <div class="push-title-row">
                <span class="push-title">电脑系统通知</span>
                <el-tag v-if="loaded && connected" size="small" type="success" effect="light">已开启</el-tag>
                <el-tag v-else-if="loaded && permission === 'denied'" size="small" type="danger" effect="light">已禁止</el-tag>
                <el-tag v-else-if="loaded && !configured" size="small" type="info" effect="light">未配置</el-tag>
                <el-tag v-else-if="loaded" size="small" type="info" effect="light">未开启</el-tag>
            </div>
            <p class="push-status" aria-live="polite">{{ status }}</p>
        </div>
        <div class="push-actions">
            <el-button
                v-if="!connected"
                size="small"
                type="primary"
                plain
                :disabled="!canEnable"
                :loading="busy"
                @click="enable"
            >
                开启电脑通知
            </el-button>
            <el-button
                v-if="connected"
                size="small"
                type="primary"
                plain
                :disabled="busy"
                :loading="busy"
                @click="sendTest"
            >
                发送测试
            </el-button>
            <el-button
                v-if="localEndpoint"
                size="small"
                :disabled="busy"
                @click="disable"
            >
                关闭本机推送
            </el-button>
            <el-button
                size="small"
                text
                :disabled="busy"
                @click="refresh"
            >
                刷新状态
            </el-button>
        </div>
    </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { webPushConfig, webPushStatus, webPushSubscribe, webPushTest, webPushUnsubscribe } from '@/api/px/life/webPush'
import { getOrSubscribe, getPushManager, supportsWebPush } from '@/utils/webPush'

defineProps({
    compact: {
        type: Boolean,
        default: false
    }
})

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
    if (!loaded.value) return '正在检查本机推送状态…'
    if (!capability.value) return '当前浏览器环境不支持网页推送，请使用 HTTPS 或 localhost 访问。'
    if (!configured.value) return '服务端尚未配置 VAPID 推送密钥。'
    if (!manager.value) return '推送服务组件未就绪，请刷新构建后的站点后再试。'
    if (permission.value === 'denied') return '浏览器已禁止通知权限，请在浏览器网站设置中允许通知后刷新。'
    return connected.value
        ? '已连接本机浏览器。关掉 PNKX 网页后，新站内信仍会通过电脑系统通知弹出。'
        : '开启后，即使关闭 PNKX 标签页，新站内信也会弹出电脑系统通知。'
})

const canEnable = computed(() =>
    loaded.value && configured.value && !!manager.value && permission.value !== 'denied' && !busy.value
)

async function inspect() {
    loaded.value = false
    connected.value = false
    configured.value = false
    manager.value = null
    problem.value = ''
    localEndpoint.value = ''
    capability.value = supportsWebPush()
    permission.value = capability.value ? Notification.permission : 'default'
    if (!capability.value) {
        loaded.value = true
        return
    }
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
        problem.value = '暂时无法查询推送状态，请点击刷新重试。'
    } finally {
        loaded.value = true
    }
}

function refresh() {
    if (!busy.value) return inspect()
}

onMounted(refresh)

async function enable() {
    if (!canEnable.value) return
    busy.value = true
    try {
        permission.value = Notification.permission === 'granted' ? 'granted' : await Notification.requestPermission()
        if (permission.value !== 'granted') return
        const current = await getOrSubscribe(manager.value, publicKey.value)
        const json = current.toJSON()
        await webPushSubscribe({ endpoint: current.endpoint, p256dh: json.keys?.p256dh, auth: json.keys?.auth })
        ElMessage.success('已开启本机电脑通知')
    } catch (e) {
        ElMessage.error(e?.message || '开启电脑通知失败')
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
        ElMessage.success('已关闭本机电脑通知')
    } catch (e) {
        ElMessage.error(e?.message || '关闭电脑通知失败')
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
        ElMessage.success('测试通知已发送，请留意电脑右上角系统通知')
    } catch (e) {
        ElMessage.error(e?.message || '测试通知发送失败')
        await inspect()
    } finally {
        busy.value = false
    }
}

defineExpose({ refresh })
</script>

<style lang="scss" scoped>
.desktop-push-setting {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 12px 16px;
    margin-bottom: 12px;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;
    background: var(--pnkx-surface-muted);

    &.is-compact {
        flex-direction: column;
        align-items: stretch;
        gap: 8px;
        margin: 0 20px 10px;
        padding: 10px 12px;
    }
}

.push-header {
    min-width: 0;
}

.push-title-row {
    display: flex;
    align-items: center;
    gap: 8px;
}

.push-title {
    font-size: 13px;
    font-weight: 600;
    color: var(--pnkx-text);
}

.push-status {
    margin: 4px 0 0;
    font-size: 12px;
    line-height: 1.5;
    color: var(--pnkx-text-muted);
}

.push-actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    flex-shrink: 0;

    :deep(.el-button + .el-button) {
        margin-left: 0;
    }
}
</style>

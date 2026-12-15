<template>
    <div class="reminder-bell navbar-action">
        <el-badge :value="unreadCount || ''" :hidden="!unreadCount" :max="99" class="bell-badge">
            <el-tooltip content="提醒中心" placement="bottom">
                <button
                    class="bell-btn"
                    type="button"
                    aria-label="提醒中心"
                    @click="visible = true"
                >
                    <el-icon>
                        <Bell/>
                    </el-icon>
                </button>
            </el-tooltip>
        </el-badge>

        <!-- 通知中心抽屉 -->
        <el-drawer
            v-model="visible"
            direction="rtl"
            size="min(460px, 100vw)"
            class="reminder-center-drawer"
            title="提醒中心"
            append-to-body
            :with-header="false"
            @open="handleOpen"
        >
            <div class="reminder-drawer">
                <div class="drawer-header">
                    <div class="drawer-heading">
                        <span class="drawer-heading-icon"><el-icon><Bell/></el-icon></span>
                        <div>
                            <h2 class="drawer-title">提醒中心</h2>
                            <p class="drawer-subtitle">待办与生活提醒，及时掌握</p>
                        </div>
                    </div>
                    <button type="button" class="drawer-close" aria-label="关闭提醒中心" @click="visible = false">
                        <el-icon><Close/></el-icon>
                    </button>
                </div>
                <el-tabs v-model="drawerTab" class="drawer-tabs">
                    <el-tab-pane label="通知" name="notifications">
                        <template #label>
                            <span class="tab-label">通知 <span v-if="unreadCount" class="tab-count">{{ unreadCount > 99 ? '99+' : unreadCount }}</span></span>
                        </template>
                        <div class="notification-panel">
                            <div class="panel-actions">
                                <span class="panel-summary">{{ unreadCount ? `${unreadCount} 条未读提醒` : '所有提醒已读' }}</span>
                                <el-button text type="primary" size="small" :disabled="!unreadCount || loading" :loading="readingAll"
                                           @click="handleReadAll">全部已读
                                </el-button>
                            </div>
                            <DesktopPushSettings ref="desktopPushRef" compact />
                            <div v-loading="loading" class="panel-list" aria-label="通知列表" :aria-busy="loading">
                                <div v-if="notificationsError && !loading" class="empty-tip" role="status">
                                    <el-icon><BellFilled/></el-icon>
                                    <p>提醒暂时加载失败</p>
                                    <el-button text type="primary" @click="loadNotifications">重新加载</el-button>
                                </div>
                                <div v-else-if="notifications.length === 0 && !loading" class="empty-tip">
                                    <el-icon><BellFilled/></el-icon>
                                    <p>暂无提醒</p><span>新的生活提醒会出现在这里</span>
                                </div>
                                <button
                                    v-for="item in notifications"
                                    type="button"
                                    :key="item.id"
                                    class="notification-item"
                                    :class="{ unread: item.status === '0' }"
                                    @click="handleClickNotification(item)"
                                >
                                    <div class="noti-top">
                                        <div class="noti-tag">
                                            <el-tag size="small" :type="sourceTagType(item.sourceType)" effect="light">
                                                {{ sourceLabel(item.sourceType) }}
                                            </el-tag>
                                        </div>
                                        <span class="noti-channel">{{ channelLabel(item.channel) }}</span>
                                        <span v-if="item.status === '0'" class="unread-dot" aria-label="未读"></span>
                                    </div>
                                    <div class="noti-body">
                                        <div class="noti-title">{{ item.title }}</div>
                                        <div class="noti-content" v-if="item.content">{{ item.content }}</div>
                                        <div class="noti-footer">
                                            <span class="noti-time">{{ formatTime(item.sendTime) }}</span>
                                            <span v-if="sourceRoute(item.sourceType, item.sourceId)" class="noti-link">查看详情 <el-icon><ArrowRight/></el-icon></span>
                                        </div>
                                    </div>
                                </button>
                            </div>
                        </div>
                    </el-tab-pane>
                    <el-tab-pane label="提醒规则" name="rules">
                        <div class="rules-panel">
                            <div class="panel-actions"><span class="panel-summary">管理提醒时间与启用状态</span></div>
                            <div v-loading="rulesLoading" class="panel-list" :aria-busy="rulesLoading">
                                <div v-if="rulesError && !rulesLoading" class="empty-tip" role="status">
                                    <el-icon><Setting/></el-icon><p>提醒规则暂时加载失败</p>
                                    <el-button text type="primary" @click="loadRules">重新加载</el-button>
                                </div>
                                <div v-else-if="rules.length === 0 && !rulesLoading" class="empty-tip">
                                    <el-icon><Setting/></el-icon>
                                    <p>暂无提醒规则<br/>可在各功能页面创建</p>
                                </div>
                                <div v-for="rule in rules" :key="rule.id" class="rule-item">
                                    <div class="rule-info">
                                        <div class="rule-top">
                                            <el-tag size="small" :type="sourceTagType(rule.sourceType)" effect="light">
                                                {{ sourceLabel(rule.sourceType) }}
                                            </el-tag>
                                            <el-tag size="small" :type="rule.enabled ? 'success' : 'info'">
                                                {{ rule.enabled ? '启用' : '停用' }}
                                            </el-tag>
                                        </div>
                                        <div class="rule-time">提醒时间：{{ formatTime(rule.remindTime) }}</div>
                                        <div class="rule-meta">提前量：{{ formatLead(rule.leadMinutes) }}</div>
                                    </div>
                                    <div class="rule-actions">
                                        <el-button text size="small" :type="rule.enabled ? 'warning' : 'primary'"
                                                   @click="handleToggleRule(rule)">
                                            {{ rule.enabled ? '停用' : '启用' }}
                                        </el-button>
                                        <el-button text size="small" type="danger" @click="handleDeleteRule(rule)">删除</el-button>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </el-tab-pane>
                </el-tabs>
            </div>
        </el-drawer>
    </div>
</template>

<script>
import {Bell, BellFilled, Close, Setting, ArrowRight} from '@element-plus/icons-vue'
import DesktopPushSettings from './DesktopPushSettings.vue'
import {
    countUnread,
    listNotifications,
    markNotificationsRead,
    listReminder,
    updateReminder,
    delReminder
} from '@/api/px/life/reminder'
import {getToken} from '@/utils/auth'

export default {
    name: 'ReminderBell',
    components: {Bell, BellFilled, Close, Setting, ArrowRight, DesktopPushSettings},
    data() {
        return {
            visible: false,
            drawerTab: 'notifications',
            unreadCount: 0,
            notifications: [],
            loading: false,
            notificationsError: false,
            readingAll: false,
            rulesError: false,
            rules: [],
            rulesLoading: false,
            ws: null,
            pollTimer: null,
            // WebSocket 重连：指数退避（1s 起，上限 60s）
            reconnectDelay: 1000,
            reconnectTimer: null,
            // 组件销毁标记：阻止销毁后继续重连
            wsClosing: false
        }
    },
    computed: {
        userId() {
            return this.$store.getters.id
        }
    },
    watch: {
        drawerTab(val) {
            this.handleTabClick(val)
        }
    },
    mounted() {
        this.refreshUnread()
        // 每 60 秒轮询未读数（WebSocket 离线兜底）
        this.pollTimer = setInterval(this.refreshUnread, 60000)
        this.connectWebSocket()
    },
    beforeUnmount() {
        // 标记关闭，阻断重连调度
        this.wsClosing = true
        if (this.reconnectTimer) clearTimeout(this.reconnectTimer)
        if (this.pollTimer) clearInterval(this.pollTimer)
        if (this.ws) {
            try {
                this.ws.onclose = null
                this.ws.onmessage = null
                this.ws.close()
            } catch (e) {
                /* ignore */
            }
        }
    },
    methods: {
        refreshUnread() {
            countUnread().then(res => {
                this.unreadCount = typeof res === 'number' ? res : (res.data || 0)
            }).catch(() => {
            })
        },
        handleOpen() {
            this.loadNotifications()
            this.$refs.desktopPushRef?.refresh()
            if (this.drawerTab === 'rules') this.loadRules()
        },
        handleTabClick(tab) {
            if (tab === 'rules' && this.rules.length === 0) {
                this.loadRules()
            }
        },
        loadRules() {
            this.rulesLoading = true
            this.rulesError = false
            listReminder({pageNum: 1, pageSize: 100}).then(res => {
                this.rules = res.rows || []
            }).catch(() => {
                this.rulesError = true
            }).finally(() => {
                this.rulesLoading = false
            })
        },
        handleToggleRule(rule) {
            const text = rule.enabled ? '停用' : '启用'
            this.$confirm(`确认${text}该提醒规则？`, '提示', {type: 'warning'}).then(() => {
                return updateReminder({id: rule.id, enabled: !rule.enabled})
            }).then(() => {
                rule.enabled = !rule.enabled
            }).catch(() => {})
        },
        handleDeleteRule(rule) {
            this.$confirm('确认删除该提醒规则？', '提示', {type: 'warning'}).then(() => {
                return delReminder(rule.id)
            }).then(() => {
                this.rules = this.rules.filter(r => r.id !== rule.id)
            }).catch(() => {})
        },
        formatLead(minutes) {
            if (minutes == null) return '-'
            if (minutes === 0) return '准点'
            if (minutes < 60) return `${minutes}分钟`
            if (minutes < 1440) return `${Math.round(minutes / 60)}小时`
            return `${Math.round(minutes / 1440)}天`
        },
        loadNotifications() {
            this.loading = true
            this.notificationsError = false
            listNotifications().then(res => {
                this.notifications = res.data || []
            }).catch(() => {
                this.notificationsError = true
            }).finally(() => {
                this.loading = false
            })
        },
        handleRead(item) {
            if (item.status !== '0') return
            markNotificationsRead([item.id]).then(() => {
                item.status = '2'
                this.refreshUnread()
            }).catch(() => {})
        },
        /**
         * 点击通知：标记已读并跳转到对应来源页面
         */
        handleClickNotification(item) {
            this.handleRead(item)
            const route = this.sourceRoute(item.sourceType, item.sourceId)
            if (route) {
                this.visible = false
                this.$nextTick(() => {
                    this.$router.push(route).catch(() => {
                    })
                })
            }
        },
        /**
         * 根据 sourceType/sourceId 映射到前端路由。
         * 生活助手目录 path=mytool，子菜单 path 拼接为 /mytool/xxx；
         * 纪念日 path 以 / 开头为绝对路径。
         */
        sourceRoute(type, sourceId) {
            switch (type) {
                case 'personal_mail':
                    return {path: '/myapp/email/'}
                case 'todo':
                    return {path: '/mytool/todo', query: {id: sourceId}}
                case 'commemoration':
                    return {path: '/commemorationDay', query: {id: sourceId}}
                case 'menstruation':
                    return {path: '/mytool/menstruationAssistant'}
                default:
                    return null
            }
        },
        handleReadAll() {
            if (this.readingAll) return
            this.readingAll = true
            markNotificationsRead([]).then(() => {
                this.notifications.forEach(n => n.status = '2')
                this.refreshUnread()
            }).catch(() => {}).finally(() => {
                this.readingAll = false
            })
        },
        /**
         * 建立 WebSocket 连接，接收后端推送的实时提醒。
         * key 为 userId（与后端 WebSocketController.sendOneMessage 一致）。
         * 断线后指数退避重连（1s→2s→…→上限 60s），网络恢复自动续上；轮询始终兜底。
         */
        connectWebSocket() {
            if (!this.userId || this.wsClosing) return
            // VUE_APP_SOCKET 本身已含 /websocket 端点路径，只需再拼 userId，避免出现 /websocket/websocket
            const base = import.meta.env.VUE_APP_SOCKET
                || (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/websocket'
            try {
                this.ws = new WebSocket(`${base}/${this.userId}?token=${getToken()}`)
                this.ws.onopen = () => {
                    this.reconnectDelay = 1000
                }
                this.ws.onmessage = (event) => {
                    this.handleWsMessage(event.data)
                }
                this.ws.onclose = () => {
                    this.scheduleReconnect()
                }
                this.ws.onerror = () => {
                    // onerror 后必然触发 onclose，统一由 onclose 处理重连
                }
            } catch (e) {
                console.warn('提醒 WebSocket 连接失败，已降级为轮询', e)
                this.scheduleReconnect()
            }
        },
        /**
         * 指数退避重连调度
         */
        scheduleReconnect() {
            if (this.wsClosing) return
            if (this.reconnectTimer) clearTimeout(this.reconnectTimer)
            const delay = this.reconnectDelay || 1000
            this.reconnectDelay = Math.min(delay * 2, 60000)
            this.reconnectTimer = setTimeout(() => this.connectWebSocket(), delay)
        },
        handleWsMessage(raw) {
            try {
                const msg = JSON.parse(raw)
                // 兼容两种消息：life_reminder（本模块）与其它
                if (msg.type === 'life_reminder' || msg.title) {
                    this.unreadCount++
                    this.$notify({
                        title: msg.title || '新提醒',
                        message: msg.content || '',
                        type: 'info',
                        duration: 6000
                    })
                }
            } catch (e) {
                /* 非 JSON 忽略 */
            }
        },
        sourceLabel(type) {
            const map = {todo: '待办', commemoration: '纪念日', menstruation: '经期', personal_mail: '个人邮箱'}
            return map[type] || '提醒'
        },
        sourceTagType(type) {
            const map = {todo: 'warning', commemoration: 'success', menstruation: 'danger'}
            return map[type] || ''
        },
        channelLabel(ch) {
            return ch === 'in_app' ? '站内信' : (ch === 'websocket' ? '站内' : (ch === 'email' ? '邮件' : ch))
        },
        formatTime(t) {
            if (!t) return ''
            return t.replace('T', ' ').substring(0, 16)
        }
    }
}
</script>

<style lang="scss" scoped>
.reminder-bell {
    display: inline-flex;
    align-items: center;

    .bell-badge {
        display: inline-flex;
        align-items: center;

        /* 角标紧贴按钮右上角，避免偏移过大 */
        :deep(.el-badge__content) {
            top: 4px;
            right: 18px;
        }
    }

    .bell-btn {
        width: 36px;
        height: 36px;
        margin-right: 10px;
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-md);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);
        cursor: pointer;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        font-size: 18px;
        transition: background-color 0.16s ease, border-color 0.16s ease, color 0.16s ease, box-shadow 0.16s ease;

        &:hover,
        &:focus-visible {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
            box-shadow: var(--pnkx-shadow-1);
            outline: none;
        }
    }
}

.reminder-drawer {
    height: 100%;
    min-height: 0;
    display: flex;
    flex-direction: column;
    color: var(--pnkx-text);
    font-size: 14px;
    line-height: 1.5;
    text-align: left;

    .drawer-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 16px;
        padding: 24px 24px 18px;
    }

    .drawer-heading { display: flex; align-items: center; gap: 12px; }
    .drawer-heading-icon {
        display: grid;
        place-items: center;
        width: 42px;
        height: 42px;
        border-radius: 14px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 21px;
        flex-shrink: 0;
    }
    .drawer-title { margin: 0; font-size: 18px; font-weight: 600; line-height: 1.5; }
    .drawer-subtitle { margin: 3px 0 0; color: var(--pnkx-text-muted); font-size: 12px; }
    .drawer-close {
        display: grid;
        place-items: center;
        flex-shrink: 0;
        width: 32px;
        height: 32px;
        padding: 0;
        border: 0;
        border-radius: 8px;
        background: transparent;
        color: var(--pnkx-text-secondary);
        font-size: 18px;
        cursor: pointer;
        &:hover { background: var(--pnkx-surface-muted); color: var(--pnkx-text); }
    }
    .drawer-tabs {
        flex: 1;
        min-height: 0;
        display: flex;
        flex-direction: column;
        overflow: hidden;
        :deep(.el-tabs__header) { margin: 0; padding: 0 24px; }
        :deep(.el-tabs__nav-wrap::after) { height: 1px; background: var(--pnkx-border); }
        :deep(.el-tabs__item) { height: 46px; }
        :deep(.el-tabs__content) { flex: 1; min-height: 0; overflow: hidden; }
        :deep(.el-tab-pane) { height: 100%; }
    }
    .tab-label { display: inline-flex; align-items: center; gap: 7px; }
    .tab-count {
        padding: 0 6px;
        border-radius: 6px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 11px;
        line-height: 18px;
    }
}

.notification-panel, .rules-panel {
    height: 100%;
    display: flex;
    flex-direction: column;
    min-height: 0;
    .panel-actions {
        display: flex;
        flex-shrink: 0;
        align-items: center;
        justify-content: space-between;
        min-height: 52px;
        padding: 8px 24px;
    }
    .panel-summary { font-size: 12px; color: var(--pnkx-text-muted); }
    .panel-list {
        flex: 1;
        min-height: 0;
        overflow-y: auto;
        overscroll-behavior: contain;
        padding: 0 20px 24px;
        scrollbar-gutter: stable;
    }
    .empty-tip {
        padding: 80px 12px;
        text-align: center;
        color: var(--pnkx-text-muted);
        .el-icon { font-size: 32px; color: var(--pnkx-text-muted); }
        p { margin: 16px 0 6px; font-size: 14px; color: var(--pnkx-text-secondary); }
        span { font-size: 12px; }
    }
}

.notification-item {
    display: block;
    width: 100%;
    margin: 0 0 10px;
    padding: 16px;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text);
    font: inherit;
    line-height: 1.5;
    text-align: left;
    cursor: pointer;
    transition: border-color 0.16s ease, background-color 0.16s ease;
    &:hover { border-color: var(--pnkx-primary); background: var(--pnkx-surface-muted); }
    &.unread { border-left: 3px solid var(--pnkx-primary); background: color-mix(in srgb, var(--pnkx-primary-soft) 28%, var(--pnkx-surface)); padding-left: 14px; }
    .noti-top { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
    .noti-channel { color: var(--pnkx-text-muted); font-size: 12px; }
    .unread-dot { margin-left: auto; width: 6px; height: 6px; border-radius: 50%; background: var(--pnkx-primary); }
    .noti-title { font-size: 14px; font-weight: 600; line-height: 1.6; overflow-wrap: anywhere; }
    .noti-content { margin-top: 6px; font-size: 13px; line-height: 1.65; color: var(--pnkx-text-secondary); overflow-wrap: anywhere; }
    .noti-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-top: 12px; }
    .noti-time { color: var(--pnkx-text-muted); font-size: 12px; }
    .noti-link { display: inline-flex; align-items: center; gap: 2px; flex-shrink: 0; color: var(--pnkx-primary); font-size: 12px; }
}

.rule-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 16px;
    margin-bottom: 10px;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;
    .rule-info { flex: 1; min-width: 0; }
    .rule-top { display: flex; gap: 8px; margin-bottom: 10px; }
    .rule-time, .rule-meta { font-size: 12px; line-height: 1.8; color: var(--pnkx-text-secondary); }
    .rule-actions { display: flex; flex-direction: column; flex-shrink: 0; gap: 4px; }
    .rule-actions .el-button + .el-button { margin-left: 0; }
}
.drawer-close:focus-visible, .notification-item:focus-visible {
    outline: 2px solid var(--pnkx-primary);
    outline-offset: 2px;
}
@media (max-width: 480px) {
    .reminder-drawer .drawer-header { padding: 20px 16px 16px; }
    .reminder-drawer .drawer-tabs :deep(.el-tabs__header) { padding: 0 16px; }
    .notification-panel, .rules-panel {
        .panel-actions { padding-inline: 16px; }
        .panel-list { padding-inline: 12px; }
    }
}
</style>

<style lang="scss">
// Drawer is teleported to body; isolate it from navbar line height and remove double padding.
.reminder-center-drawer {
    --el-drawer-padding-primary: 0;
    line-height: 1.5;
    .el-drawer__body { padding: 0; overflow: hidden; }
}
</style>

<template>
    <div class="reminder-page">
        <!-- Tabs：全部 / 未读（红点角标） -->
        <van-tabs
            v-model:active="currentTab"
            class="reminder-tabs"
            line-width="24px"
            color="var(--pnkx-primary)"
            title-active-color="var(--pnkx-primary)"
            title-inactive-color="var(--pnkx-text-secondary)"
            sticky
            :offset-top="46"
        >
            <van-tab name="all" title="全部" />
            <van-tab name="unread">
                <template #title>
                    <span class="reminder-tab-title">未读</span>
                    <span v-if="unreadCount > 0" class="m-dot reminder-tab-badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
                </template>
            </van-tab>
        </van-tabs>

        <!-- 提醒偏好入口 -->
        <div class="m-page">
            <van-cell-group :border="false" class="m-cell-card preference-entry" @click="openPreference">
                <van-cell is-link :border="false">
                    <template #icon>
                        <span class="preference-entry__icon"><van-icon name="setting-o" /></span>
                    </template>
                    <template #title>
                        <div class="preference-entry__title">提醒渠道与免打扰</div>
                        <div class="preference-entry__desc">站内提醒 / 浏览器通知 / 邮件</div>
                    </template>
                </van-cell>
            </van-cell-group>

            <!-- 我的自定义提醒：按天 / 周 / 月重复，可暂停、恢复、删除 -->
            <van-cell-group :border="false" class="m-cell-card my-reminders">
                <van-cell :border="false">
                    <template #icon>
                        <span class="preference-entry__icon"><van-icon name="clock-o" /></span>
                    </template>
                    <template #title>
                        <div class="preference-entry__title">我的提醒</div>
                        <div class="preference-entry__desc">按天、周、月重复的独立提醒</div>
                    </template>
                    <template #value>
                        <van-button size="small" round type="primary" icon="plus" @click="openForm()">新建</van-button>
                    </template>
                </van-cell>
                <div v-if="reminders.length" class="reminder-list">
                    <van-swipe-cell v-for="item in reminders" :key="item.id">
                        <div class="reminder-row" @click="openForm(item)">
                            <div class="reminder-row__body">
                                <div class="reminder-row__title">{{ item.title || '自定义提醒' }}</div>
                                <div class="reminder-row__desc">
                                    {{ repeatLabel(item) }} · 下次 {{ formatTime(item.remindTime) }}
                                </div>
                            </div>
                            <van-switch :model-value="!!item.enabled" size="20px"
                                        @update:model-value="toggleReminder(item, $event)" @click.stop />
                        </div>
                        <template #right>
                            <van-button square type="danger" text="删除" class="reminder-row__delete"
                                        @click="removeReminder(item)" />
                        </template>
                    </van-swipe-cell>
                </div>
                <div v-else class="my-reminders__empty">还没有自定义提醒</div>
            </van-cell-group>

            <!-- 通知列表 -->
            <van-pull-refresh v-model="refreshing" class="m-pull" @refresh="onRefresh">
                <div v-if="loadError" class="m-card reminder-error">
                    <span>{{ loadError }}</span>
                    <van-button size="small" type="primary" plain @click="loadData">重试</van-button>
                </div>
                <div v-if="filteredList.length > 0" class="notice-list">
                    <van-swipe-cell v-for="item in filteredList" :key="item.id" class="notice-swipe">
                        <div class="notice" :class="{ 'notice--unread': item.status !== '2' }" @click="openNotice(item)">
                            <div class="notice__icon" :class="'notice__icon--' + iconOf(item).tone">
                                <span class="notice__emoji">{{ iconOf(item).emoji }}</span>
                            </div>
                            <div class="notice__body">
                                <div class="notice__top">
                                    <span class="notice__title">{{ item.title }}</span>
                                    <span v-if="item.status !== '2'" class="notice__dot"></span>
                                </div>
                                <div class="notice__content">{{ item.content }}</div>
                                <div class="notice__time">{{ formatTime(item.sendTime) }}</div>
                                <div v-if="item.status === '1'" class="notice__retry" @click.stop="retry(item)">发送失败，点击重试</div>
                            </div>
                        </div>
                        <template #right>
                            <van-button square type="danger" text="删除" class="notice__delete" @click="deleteOne(item)" />
                        </template>
                    </van-swipe-cell>
                </div>
                <div v-else class="m-empty">
                    <span class="reminder-empty__emoji">{{ currentTab === 'unread' ? '✅' : '🔔' }}</span>
                    <span>{{ currentTab === 'unread' ? '没有未读通知' : '暂无通知' }}</span>
                </div>
            </van-pull-refresh>
        </div>

        <!-- 新建 / 编辑提醒 -->
        <van-popup :show="formOpen" position="bottom" round closeable teleport="body" class="reminder-form"
                   @update:show="formOpen = $event">
            <div class="reminder-form__title">{{ form.id ? '编辑提醒' : '新建提醒' }}</div>
            <van-cell-group :border="false">
                <van-field v-model="form.title" label="事项" placeholder="如：喝水、交周报" maxlength="100" />
                <van-field label="下次提醒" required>
                    <template #input>
                        <input class="reminder-form__datetime" type="datetime-local" v-model="form.remindTime">
                    </template>
                </van-field>
                <van-field label="重复">
                    <template #input>
                        <van-radio-group v-model="form.repeatType" direction="horizontal" @change="form.repeatDays = []">
                            <van-radio name="none">不重复</van-radio>
                            <van-radio name="daily">按天</van-radio>
                            <van-radio name="weekly">按周</van-radio>
                            <van-radio name="monthly">按月</van-radio>
                        </van-radio-group>
                    </template>
                </van-field>
                <van-field v-if="form.repeatType !== 'none'" label="间隔">
                    <template #input>
                        <van-stepper v-model="form.repeatInterval" :min="1" :max="365" integer />
                        <span class="reminder-form__unit">{{ intervalUnit }}</span>
                    </template>
                </van-field>
                <van-field v-if="form.repeatType === 'weekly'" label="星期">
                    <template #input>
                        <van-checkbox-group v-model="form.repeatDays" direction="horizontal">
                            <van-checkbox v-for="(label, index) in weekdayLabels" :key="label" :name="index + 1">{{ label }}</van-checkbox>
                        </van-checkbox-group>
                    </template>
                </van-field>
                <van-field v-if="form.repeatType === 'monthly'" label="日号">
                    <template #input>
                        <van-checkbox-group v-model="form.repeatDays" class="reminder-form__days">
                            <van-checkbox v-for="day in 31" :key="day" :name="day">{{ day }}</van-checkbox>
                        </van-checkbox-group>
                    </template>
                </van-field>
            </van-cell-group>
            <div class="reminder-form__actions">
                <van-button round type="primary" block @click="saveReminder">{{ form.id ? '保存' : '创建' }}</van-button>
            </div>
        </van-popup>

        <!-- 全部标为已读 -->
        <div v-if="unreadCount > 0" class="m-sticky-actions">
            <van-button round type="primary" block @click="markAllRead">全部标为已读</van-button>
        </div>
    </div>
</template>

<script>
import {
    listReminder,
    addReminder,
    updateReminder,
    delReminder,
    listNotifications,
    countUnread,
    markNotificationsRead,
    deleteNotification,
    retryNotification
} from '@/api/px/life/reminder'
import { showToast, showDialog, mConfirm, mSuccess } from '@/mobile/utils/ui'

const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
// 自定义提醒表单的初始值
const emptyForm = () => ({id: null, title: '', remindTime: '', repeatType: 'none', repeatInterval: 1, repeatDays: []})

export default {
    name: 'MReminder',
    data() {
        return {
            currentTab: 'all',
            list: [],
            loadError: '',
            unreadCount: 0,
            refreshing: false,
            // 我的自定义提醒
            reminders: [],
            formOpen: false,
            form: emptyForm(),
            weekdayLabels: WEEKDAY_LABELS
        }
    },
    computed: {
        intervalUnit() {
            return {daily: '天', weekly: '周', monthly: '月'}[this.form.repeatType] || ''
        },
        filteredList() {
            if (this.currentTab === 'unread') {
                return this.list.filter(item => item.status !== '2')
            }
            return this.list
        }
    },
    activated() {
        this.loadData()
    },
    mounted() {
        this.loadData()
    },
    methods: {
        async loadData() {
            this.loadError = ''
            try {
                const [listRes, countRes] = await Promise.all([
                    listNotifications(),
                    countUnread()
                ])
                this.list = listRes.data || []
                this.unreadCount = countRes.data || 0
            } catch (e) {
                this.loadError = '通知列表加载失败，请重试'
                showToast('加载失败')
            }
            this.loadReminders()
        },
        async loadReminders() {
            try {
                const res = await listReminder({sourceType: 'custom', pageNum: 1, pageSize: 100})
                this.reminders = res.rows || []
            } catch (e) {
                // 提醒列表加载失败不阻断通知列表
            }
        },
        repeatLabel(item) {
            const type = item.repeatType || 'none'
            if (type === 'none') return '不重复'
            const interval = item.repeatInterval || 1
            const every = type === 'daily'
                ? (interval === 1 ? '每天' : `每${interval}天`)
                : (interval === 1 ? `每${{weekly: '周', monthly: '月'}[type]}` : `每${interval}${{weekly: '周', monthly: '月'}[type]}`)
            const days = String(item.repeatDays || '').split(',').filter(Boolean)
            if (type === 'weekly') return every + days.map(day => WEEKDAY_LABELS[day - 1]).join('、')
            if (type === 'monthly') return every + days.map(day => `${day}日`).join('、')
            return every
        },
        openForm(item) {
            if (!item) {
                this.form = emptyForm()
            } else {
                // 原生 datetime-local 控件使用 YYYY-MM-DDTHH:mm
                const local = item.remindTime ? String(item.remindTime).slice(0, 16).replace(' ', 'T') : ''
                this.form = {
                    id: item.id,
                    title: item.title || '',
                    remindTime: local,
                    repeatType: item.repeatType || 'none',
                    repeatInterval: item.repeatInterval || 1,
                    repeatDays: String(item.repeatDays || '').split(',').filter(Boolean).map(Number)
                }
            }
            this.formOpen = true
        },
        async saveReminder() {
            const repeating = ['weekly', 'monthly'].includes(this.form.repeatType)
            if (!this.form.title.trim()) {
                showToast('请填写提醒事项')
                return
            }
            if (!this.form.remindTime) {
                showToast('请选择下次提醒时间')
                return
            }
            if (repeating && !this.form.repeatDays.length) {
                showToast(this.form.repeatType === 'weekly' ? '请选择重复星期' : '请选择重复日号')
                return
            }
            const payload = {
                id: this.form.id,
                sourceType: 'custom',
                sourceId: 0,
                title: this.form.title.trim(),
                remindTime: this.form.remindTime.replace('T', ' ') + ':00',
                leadMinutes: 0,
                repeatType: this.form.repeatType,
                repeatInterval: this.form.repeatType === 'none' ? 1 : this.form.repeatInterval,
                repeatDays: repeating ? [...this.form.repeatDays].sort((a, b) => a - b).join(',') : null
            }
            try {
                await (payload.id ? updateReminder(payload) : addReminder(payload))
            } catch (e) {
                showToast('保存失败')
                return
            }
            this.formOpen = false
            mSuccess(payload.id ? '已保存' : '已创建')
            this.loadReminders()
        },
        async toggleReminder(item, enabled) {
            try {
                await updateReminder({id: item.id, enabled})
            } catch (e) {
                showToast('操作失败')
                return
            }
            item.enabled = enabled
            showToast(enabled ? '已恢复' : '已暂停')
        },
        async removeReminder(item) {
            try {
                await mConfirm('提示', `确认删除提醒“${item.title || '自定义提醒'}”？`)
            } catch (e) {
                return
            }
            try {
                await delReminder(item.id)
            } catch (e) {
                showToast('删除失败')
                return
            }
            this.reminders = this.reminders.filter(r => r.id !== item.id)
            showToast('已删除')
        },
        async onRefresh() {
            await this.loadData()
            this.refreshing = false
        },
        openPreference() {
            this.go('/m/reminder/settings')
        },
        /**
         * 跳转（目标路由可能未注册，兜底提示）
         */
        go(path) {
            if (path && this.$router.resolve(path).matched.length > 0) {
                this.$router.push(path)
            } else {
                showToast('功能即将上线')
            }
        },
        iconOf(item) {
            const map = {
                custom: { emoji: '⏰', tone: 'primary' },
                personal_mail: { emoji: '✉️', tone: 'info' },
                inventory: { emoji: '🧺', tone: 'warning' },
                commemoration: { emoji: '🎂', tone: 'warning' },
                menstruation: { emoji: '🌸', tone: 'danger' },
                lovers_card: { emoji: '💕', tone: 'danger' },
                todo: { emoji: '📋', tone: 'primary' }
            }
            return map[item.sourceType] || { emoji: '🔔', tone: 'info' }
        },
        formatTime(time) {
            if (!time) return ''
            return this.parseTime(time, '{m}-{d} {h}:{i}')
        },
        async openNotice(item) {
            // 点击未读通知 → 标记已读
            if (item.status !== '2') {
                try {
                    await markNotificationsRead([item.id])
                } catch (e) {
                    // 标记失败不阻断查看
                }
                item.status = '2'
                this.unreadCount = Math.max(0, this.unreadCount - 1)
            }
            const target = this.noticeTarget(item)
            if (target) {
                this.go(target)
                return
            }
            showDialog({
                title: item.title || '通知',
                message: item.content || '暂无内容'
            })
        },
        noticeTarget(item) {
            if (!item.sourceId && item.sourceType !== 'menstruation') return ''
            const routes = {
                todo: '/m/todo/edit?id=' + item.sourceId,
                commemoration: '/m/commemoration-day/add?id=' + item.sourceId,
                menstruation: '/m/menstruation'
            }
            return routes[item.sourceType] || ''
        },
        async retry(item) {
            try {
                await retryNotification(item.id)
            } catch (e) {
                showToast('重试失败')
                return
            }
            item.status = '0'
            mSuccess('已重新发送')
        },
        async deleteOne(item) {
            try {
                await mConfirm('提示', '确认删除这条通知？')
            } catch (e) {
                return
            }
            await deleteNotification(item.id)
            this.list = this.list.filter(n => n.id !== item.id)
            if (item.status !== '2') {
                this.unreadCount = Math.max(0, this.unreadCount - 1)
            }
            showToast('已删除')
        },
        async markAllRead() {
            try {
                await mConfirm('提示', '将全部未读通知标为已读？')
            } catch (e) {
                return
            }
            await markNotificationsRead([])
            this.list.forEach(n => { n.status = '2' })
            this.unreadCount = 0
            showToast('已全部已读')
        }
    }
}
</script>

<style lang="scss" scoped>
.reminder-page {
    min-height: calc(100vh - 46px);
    background: var(--pnkx-bg);
    padding-bottom: calc(84px + env(safe-area-inset-bottom));
}

.reminder-tabs {
    :deep(.van-tabs__nav) {
        background: var(--pnkx-surface);
    }
}

.reminder-tab-title {
    margin-right: 4px;
}

.reminder-tab-badge {
    margin-left: 2px;
    vertical-align: 2px;
}

.preference-entry {
    margin-bottom: 12px;

    &__icon {
        width: 34px;
        height: 34px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        margin-right: 10px;
        font-size: 16px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
    }

    &__title {
        font-size: 14px;
        font-weight: 500;
        color: var(--pnkx-text);
        line-height: 1.3;
    }

    &__desc {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        margin-top: 3px;
        line-height: 1.3;
    }
}

.my-reminders {
    margin-bottom: 12px;

    &__empty {
        padding: 12px 16px 16px 58px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }
}

.reminder-error {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    color: var(--pnkx-danger);
    font-size: 13px;
}

.reminder-row {
    display: flex;
    align-items: center;
    min-height: 52px;
    padding: 10px 16px 10px 0;

    &__body {
        flex: 1;
        min-width: 0;
        margin-left: 58px;
    }

    &__title {
        font-size: 14px;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__desc {
        margin-top: 2px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }

    &__delete {
        height: 100%;
    }
}

.reminder-form {
    padding: 20px 0 16px;

    &__title {
        padding: 0 20px 12px;
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    // 原生 datetime-local：撑满单元格并与 Vant 字段字号一致
    &__datetime {
        width: 100%;
        border: none;
        outline: none;
        font: inherit;
        color: var(--pnkx-text);
        background: transparent;
    }

    &__unit {
        margin-left: 8px;
        font-size: 13px;
        color: var(--pnkx-text-secondary);
    }

    &__days {
        display: grid;
        grid-template-columns: repeat(7, 1fr);
        gap: 8px 4px;
    }

    &__actions {
        padding: 12px 16px calc(16px + env(safe-area-inset-bottom));
    }
}

.notice-list {
    .notice-swipe {
        margin-bottom: 10px;
        border-radius: 12px;
        overflow: hidden;
    }
}

.reminder-empty__emoji {
    font-size: 44px;
    opacity: 0.6;
}

.notice {
    display: flex;
    align-items: flex-start;
    background: var(--pnkx-surface);
    padding: 12px;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;

    &--unread {
        border-left: 3px solid var(--pnkx-primary);
    }

    &__icon {
        width: 36px;
        height: 36px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
        margin-right: 10px;

        &--primary { background: var(--pnkx-primary-soft); }
        &--danger { background: var(--pnkx-danger-soft); }
        &--warning { background: var(--pnkx-warning-soft); }
        &--info { background: var(--pnkx-info-soft); }
    }

    &__emoji {
        font-size: 18px;
        line-height: 1;
    }

    &__body {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
    }

    &__top {
        display: flex;
        align-items: center;
    }

    &__title {
        flex: 1;
        font-size: 14px;
        font-weight: 600;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__dot {
        width: 7px;
        height: 7px;
        border-radius: 50%;
        background: var(--pnkx-danger);
        flex-shrink: 0;
        margin-left: 6px;
    }

    &__content {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        line-height: 1.5;
        margin-top: 4px;
        display: -webkit-box;
        -webkit-box-orient: vertical;
        -webkit-line-clamp: 2;
        overflow: hidden;
    }

    &__time {
        font-size: 11px;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;
        margin-top: 4px;
    }

    &__retry {
        display: inline-flex;
        align-items: center;
        min-height: 36px;
        margin-top: 4px;
        color: var(--pnkx-danger);
        font-size: 12px;
        font-weight: 500;
    }

    &__delete {
        height: 100%;
    }
}
</style>

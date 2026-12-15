<template>
    <div class="app-container reminder-center pnkx-table-layout">
        <DesktopPushSettings />
        <el-tabs v-model="activeTab" class="reminder-tabs pnkx-table-tabs" @tab-change="handleTabChange">
            <!-- ============ 提醒配置 ============ -->
            <el-tab-pane label="提醒配置" name="config" class="pnkx-table-layout">
                <div v-if="configError" class="panel-error">
                    <el-alert :title="configError" type="error" :closable="false" show-icon>
                        <template #default>
                            <el-button size="small" type="primary" plain @click="getConfigList">重试</el-button>
                        </template>
                    </el-alert>
                </div>
                <el-form :model="queryParams" ref="queryForm" :inline="true" label-width="80px">
                    <el-form-item label="来源类型" prop="sourceType">
                        <el-select v-model="queryParams.sourceType" placeholder="全部" clearable style="width: 140px">
                            <el-option v-for="(label, key) in sourceTypeMap" :key="key" :label="label"
                                       :value="key"/>
                        </el-select>
                    </el-form-item>
                    <el-form-item label="启用状态" prop="enabled">
                        <el-select v-model="queryParams.enabled" placeholder="全部" clearable style="width: 120px">
                            <el-option label="启用" :value="true"/>
                            <el-option label="停用" :value="false"/>
                        </el-select>
                    </el-form-item>
                    <el-form-item>
                        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
                        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
                    </el-form-item>
                </el-form>

                <el-row :gutter="10" class="mb8">
                    <el-col :span="1.5">
                        <el-button type="primary" plain icon="Plus" @click="handleAdd">新增提醒</el-button>
                    </el-col>
                </el-row>

                <el-table ref="configTableRef" v-loading="loading" :data="configList" border stripe
                          height="100%" class="pnkx-table-region">
                    <el-table-column label="来源" align="center" width="90">
                        <template #default="{row}">
                            <el-tag :type="sourceTagType(row.sourceType)" effect="light" size="small">
                                {{ sourceTypeMap[row.sourceType] || row.sourceType }}
                            </el-tag>
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="来源ID" align="center" width="80">
                        <template #default="{row}">
                            {{ row.sourceType === 'custom' ? '-' : row.sourceId }}
                        </template>
                    </el-table-column>
                    <el-table-column label="事项" min-width="140" show-overflow-tooltip>
                        <template #default="{row}">
                            {{ row.sourceType === 'custom' ? (row.title || '自定义提醒') : (row.title || row.remark || '-') }}
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="周期" align="center" min-width="130">
                        <template #default="{row}">
                            {{ row.sourceType === 'custom' ? repeatLabel(row) : '-' }}
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="节点" align="center" width="90">
                        <template #default="{row}">
                            <el-tag v-if="row.stage && row.stage !== 'custom'" type="warning" effect="plain" size="small">
                                {{ row.stageLabel || row.stage }}
                            </el-tag>
                            <span v-else>自定义</span>
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="接收用户" align="center" prop="userId" width="90"/>
                    <el-table-column label="提醒时间" align="center" width="150">
                        <template #default="{row}">
                            <span class="num-text">{{ parseTime(row.remindTime) }}</span>
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="提前量" align="center" width="90">
                        <template #default="{row}">
                            {{ row.stage && row.stage !== 'custom' ? '-' : formatLead(row.leadMinutes) }}
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="上次触发" align="center" width="150">
                        <template #default="{row}">
                            <span v-if="row.lastTriggeredTime" class="num-text">{{ parseTime(row.lastTriggeredTime) }}</span>
                            <span v-else class="text-muted">未触发</span>
                        </template>
                    </el-table-column>
                    <el-table-column label="状态" align="center" width="76">
                        <template #default="{row}">
                            <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
                                {{ row.enabled ? '启用' : '停用' }}
                            </el-tag>
                        </template>
                    </el-table-column>
                    <el-table-column v-if="!isNarrow" label="备注" prop="remark" show-overflow-tooltip/>
                    <el-table-column label="操作" align="center" width="164">
                        <template #default="{row}">
                            <div class="row-actions">
                                <el-button v-if="row.sourceType === 'custom'" link type="primary" @click="handleEdit(row)">编辑</el-button>
                                <el-button link type="primary" @click="handleToggle(row)">
                                    {{ row.enabled ? '停用' : '启用' }}
                                </el-button>
                                <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
                            </div>
                        </template>
                    </el-table-column>
                    <template #empty>
                        <div class="table-empty">
                            <p v-if="queryParams.sourceType || queryParams.enabled !== undefined">当前筛选条件下暂无提醒配置</p>
                            <p v-else>暂无提醒配置，点击“新增提醒”创建</p>
                            <el-button v-if="queryParams.sourceType || queryParams.enabled !== undefined" size="small" @click="resetQuery">清空筛选</el-button>
                        </div>
                    </template>
                </el-table>

                <pagination
                    v-show="total > 0"
                    :total="total"
                    v-model:page="queryParams.pageNum"
                    v-model:limit="queryParams.pageSize"
                    @pagination="getConfigList"
                />
            </el-tab-pane>

            <!-- ============ 通知记录 ============ -->
            <el-tab-pane label="通知记录" name="notifications" class="pnkx-table-layout">
                <div v-if="notifError" class="panel-error">
                    <el-alert :title="notifError" type="error" :closable="false" show-icon>
                        <template #default>
                            <el-button size="small" type="primary" plain @click="getNotificationList">重试</el-button>
                        </template>
                    </el-alert>
                </div>
                <div class="panel-actions">
                    <el-select v-model="notifFilter.channel" placeholder="全部渠道" clearable size="small" style="width: 120px">
                        <el-option v-for="(label, key) in channelMap" :key="key" :label="label" :value="key"/>
                    </el-select>
                    <el-select v-model="notifFilter.status" placeholder="全部状态" clearable size="small" style="width: 110px">
                        <el-option v-for="(label, key) in notifStatusMap" :key="key" :label="label" :value="key"/>
                    </el-select>
                    <el-button type="primary" plain size="small" :disabled="!notifUnread" @click="handleReadAllNotif">
                        全部已读
                    </el-button>
                    <el-button size="small" @click="getNotificationList">刷新</el-button>
                </div>
                <el-table ref="notifTableRef" v-loading="notifLoading" :data="filteredNotifications" border stripe
                          height="100%" class="pnkx-table-region">
                    <el-table-column label="来源" align="center" width="96">
                        <template #default="{row}">
                            <el-tag :type="sourceTagType(row.sourceType)" effect="light" size="small">
                                {{ sourceTypeMap[row.sourceType] || '提醒' }}
                            </el-tag>
                        </template>
                    </el-table-column>
                    <el-table-column label="标题" prop="title" show-overflow-tooltip min-width="160"/>
                    <el-table-column v-if="!isNarrow" label="内容" prop="content" show-overflow-tooltip min-width="180"/>
                    <el-table-column v-if="!isNarrow" label="渠道" align="center" width="80">
                        <template #default="{row}">
                            {{ channelMap[row.channel] || row.channel }}
                        </template>
                    </el-table-column>
                    <el-table-column label="发送时间" align="center" width="150">
                        <template #default="{row}">
                            <span class="num-text">{{ parseTime(row.sendTime) }}</span>
                        </template>
                    </el-table-column>
                    <el-table-column label="状态" align="center" width="76">
                        <template #default="{row}">
                            <el-tag :type="notifStatusType(row.status)" size="small">
                                {{ notifStatusMap[row.status] }}
                            </el-tag>
                        </template>
                    </el-table-column>
                </el-table>
            </el-tab-pane>
        </el-tabs>

        <!-- 自定义提醒的新增 / 编辑：可按天、周、月重复 -->
        <el-dialog :title="form.id ? '编辑提醒' : '新增提醒'" v-model="formOpen" width="560px" append-to-body>
            <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
                <el-form-item label="提醒事项" prop="title">
                    <el-input v-model="form.title" maxlength="100" show-word-limit placeholder="如：喝水、交周报"/>
                </el-form-item>
                <el-form-item label="下次提醒" prop="remindTime">
                    <el-date-picker v-model="form.remindTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss"
                                    placeholder="选择日期与时间" style="width: 100%"/>
                </el-form-item>
                <el-form-item label="重复" prop="repeatType">
                    <el-select v-model="form.repeatType" style="width: 120px" @change="handleRepeatTypeChange">
                        <el-option v-for="(label, key) in repeatTypeMap" :key="key" :label="label" :value="key"/>
                    </el-select>
                    <template v-if="form.repeatType !== 'none'">
                        <el-input-number v-model="form.repeatInterval" :min="1" :max="365" controls-position="right"
                                         style="width: 110px; margin-left: 8px"/>
                        <span class="interval-unit">{{ intervalUnit }}</span>
                    </template>
                </el-form-item>
                <el-form-item v-if="form.repeatType === 'weekly'" label="重复星期" prop="repeatDays">
                    <el-checkbox-group v-model="form.repeatDays">
                        <el-checkbox v-for="(label, index) in weekdayLabels" :key="label" :label="index + 1">{{ label }}</el-checkbox>
                    </el-checkbox-group>
                </el-form-item>
                <el-form-item v-if="form.repeatType === 'monthly'" label="重复日号" prop="repeatDays">
                    <el-select v-model="form.repeatDays" multiple collapse-tags collapse-tags-tooltip
                               placeholder="选择每月几号" style="width: 100%">
                        <el-option v-for="day in 31" :key="day" :label="day + '日'" :value="day"/>
                    </el-select>
                </el-form-item>
                <el-form-item v-if="form.repeatType !== 'none'" label="">
                    <span class="form-hint">下一个重复日不存在时取当月最后一天；暂停后恢复不会补发错过的提醒。</span>
                </el-form-item>
            </el-form>
            <template #footer>
                <el-button @click="formOpen = false">取 消</el-button>
                <el-button type="primary" @click="submitForm">确 定</el-button>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import {
    listReminder,
    getReminder,
    addReminder,
    delReminder,
    updateReminder,
    listNotifications,
    markNotificationsRead
} from '@/api/px/life/reminder'
import { markWorkbenchChanged } from '@/views/homepage/workbench/routes'
import { useNarrowScreen } from '@/composables/useNarrowScreen'
import DesktopPushSettings from '@/components/ReminderBell/DesktopPushSettings.vue'

// 自定义提醒表单的初始值
const emptyForm = () => ({id: null, title: '', remindTime: '', repeatType: 'none', repeatInterval: 1, repeatDays: []})

export default {
    name: 'ReminderCenter',
    components: { DesktopPushSettings },
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    data() {
        return {
            activeTab: 'config',
            // 配置列表
            loading: false,
            configError: '',
            configList: [],
            total: 0,
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                sourceType: undefined,
                enabled: undefined
            },
            // 通知记录
            notifLoading: false,
            notifError: '',
            notifFilter: {
                channel: undefined,
                status: undefined
            },
            notificationList: [],
            notifUnread: 0,
            // 字典
            sourceTypeMap: {
                custom: '自定义',
                personal_mail: '个人邮箱',
                todo: '待办',
                commemoration: '纪念日',
                menstruation: '经期'
            },
            repeatTypeMap: {
                none: '不重复',
                daily: '按天',
                weekly: '按周',
                monthly: '按月'
            },
            weekdayLabels: ['周一', '周二', '周三', '周四', '周五', '周六', '周日'],
            // 自定义提醒表单
            formOpen: false,
            form: emptyForm(),
            rules: {
                title: [{required: true, message: '请填写提醒事项', trigger: 'blur'}],
                remindTime: [{required: true, message: '请选择提醒时间', trigger: 'change'}],
                repeatDays: [{type: 'array', required: true, message: '请至少选择一天', trigger: 'change'}]
            },
            channelMap: {
                websocket: '站内',
                in_app: '站内信',
                email: '邮件',
                unipush: '推送'
            },
            notifStatusMap: {
                '0': '未读',
                '1': '失败',
                '2': '已读'
            }
        }
    },
    computed: {
        intervalUnit() {
            return {daily: '天', weekly: '周', monthly: '月'}[this.form.repeatType] || ''
        },
        filteredNotifications() {
            return (this.notificationList || []).filter(item => {
                if (this.notifFilter.channel && item.channel !== this.notifFilter.channel) return false
                if (this.notifFilter.status && String(item.status) !== String(this.notifFilter.status)) return false
                return true
            })
        }
    },
    watch: {
        isNarrow() {
            this.relayoutTables()
        }
    },
    created() {
        this.getConfigList()
        this.getNotificationList()
    },
    methods: {
        relayoutTables() {
            this.$nextTick(() => {
                this.$refs.configTableRef?.doLayout?.()
                this.$refs.notifTableRef?.doLayout?.()
            })
        },
        handleTabChange() {
            this.relayoutTables()
        },
        getConfigList() {
            this.loading = true
            this.configError = ''
            listReminder(this.queryParams).then(res => {
                this.configList = res.rows || []
                this.total = res.total || 0
                this.relayoutTables()
            }).catch(err => {
                this.configError = (err && err.message) || '提醒配置加载失败，请重试'
            }).finally(() => {
                this.loading = false
            })
        },
        getNotificationList() {
            this.notifLoading = true
            this.notifError = ''
            listNotifications().then(res => {
                this.notificationList = res.data || []
                this.notifUnread = this.notificationList.filter(n => n.status === '0').length
                this.relayoutTables()
            }).catch(err => {
                this.notifError = (err && err.message) || '通知记录加载失败，请重试'
            }).finally(() => {
                this.notifLoading = false
            })
        },
        handleQuery() {
            this.queryParams.pageNum = 1
            this.getConfigList()
        },
        resetQuery() {
            this.queryParams = {pageNum: 1, pageSize: 10, sourceType: undefined, enabled: undefined}
            this.getConfigList()
        },
        handleToggle(row) {
            const text = row.enabled ? '停用' : '启用'
            this.$modal.confirm(`确认${text}该提醒？`).then(() => {
                return updateReminder({id: row.id, enabled: !row.enabled})
            }).then(() => {
                this.$modal.msgSuccess(`${text}成功`)
                this.getConfigList()
            }).catch(() => {
            })
        },
        handleAdd() {
            this.form = emptyForm()
            this.formOpen = true
            this.$nextTick(() => this.$refs.formRef && this.$refs.formRef.clearValidate())
        },
        handleEdit(row) {
            getReminder(row.id).then(res => {
                const data = res.data || {}
                this.form = {
                    id: data.id,
                    title: data.title || '',
                    remindTime: data.remindTime ? this.parseTime(data.remindTime) : '',
                    repeatType: data.repeatType || 'none',
                    repeatInterval: data.repeatInterval || 1,
                    repeatDays: String(data.repeatDays || '').split(',').filter(Boolean).map(Number)
                }
                this.formOpen = true
                this.$nextTick(() => this.$refs.formRef && this.$refs.formRef.clearValidate())
            })
        },
        handleRepeatTypeChange() {
            // 切换重复类型后原先选的星期 / 日号不再适用
            this.form.repeatDays = []
        },
        submitForm() {
            this.$refs.formRef.validate(valid => {
                if (!valid) return
                const payload = {
                    id: this.form.id,
                    sourceType: 'custom',
                    sourceId: 0,
                    title: this.form.title.trim(),
                    remindTime: this.form.remindTime,
                    leadMinutes: 0,
                    repeatType: this.form.repeatType,
                    repeatInterval: this.form.repeatType === 'none' ? 1 : this.form.repeatInterval,
                    repeatDays: ['weekly', 'monthly'].includes(this.form.repeatType)
                        ? [...this.form.repeatDays].sort((a, b) => a - b).join(',')
                        : null
                }
                const request = payload.id ? updateReminder(payload) : addReminder(payload)
                request.then(() => {
                    this.$modal.msgSuccess(payload.id ? '修改成功' : '新增成功')
                    this.formOpen = false
                    this.getConfigList()
                })
            })
        },
        repeatLabel(row) {
            const type = row.repeatType || 'none'
            if (type === 'none') return '不重复'
            const interval = row.repeatInterval || 1
            const every = type === 'daily'
                ? (interval === 1 ? '每天' : `每${interval}天`)
                : (interval === 1 ? `每${{weekly: '周', monthly: '月'}[type]}` : `每${interval}${{weekly: '周', monthly: '月'}[type]}`)
            const days = String(row.repeatDays || '').split(',').filter(Boolean)
            if (type === 'weekly') return every + days.map(day => this.weekdayLabels[day - 1]).join('、')
            if (type === 'monthly') return every + days.map(day => `${day}日`).join('、')
            return every
        },
        handleDelete(row) {
            this.$modal.confirm('确认删除该提醒配置？').then(() => {
                return delReminder(row.id)
            }).then(() => {
                this.$modal.msgSuccess('删除成功')
                this.getConfigList()
            }).catch(() => {
            })
        },
        handleReadAllNotif() {
            markNotificationsRead([]).then(() => {
                markWorkbenchChanged('reminder')
                this.$modal.msgSuccess('已全部标记已读')
                this.getNotificationList()
            })
        },
        formatLead(minutes) {
            if (minutes == null) return '-'
            if (minutes === 0) return '准点'
            if (minutes < 60) return `${minutes}分钟`
            if (minutes < 1440) return `${Math.round(minutes / 60)}小时`
            return `${Math.round(minutes / 1440)}天`
        },
        sourceTagType(type) {
            const map = {custom: 'primary', todo: 'warning', commemoration: 'success', menstruation: 'danger'}
            return map[type] || ''
        },
        notifStatusType(status) {
            const map = {'0': 'danger', '1': 'warning', '2': 'info'}
            return map[status] || ''
        }
    }
}
</script>

<style lang="scss" scoped>
.reminder-center {
    .reminder-tabs {
        margin-top: -8px;
    }

    .panel-error {
        margin-bottom: 12px;
    }

    .panel-actions {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 8px;
        margin-bottom: 12px;
    }

    .num-text {
        font-variant-numeric: tabular-nums;
    }

    .row-actions {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        gap: 4px;
        white-space: nowrap;
    }

    .table-empty {
        padding: 24px 12px;
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 8px;
        color: var(--pnkx-text-secondary);

        p {
            margin: 0;
            font-size: 13px;
        }
    }

    .text-muted {
        color: var(--pnkx-text-placeholder);
    }

    .interval-unit {
        margin-left: 6px;
    }

    .form-hint {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        line-height: 1.6;
    }
}
</style>

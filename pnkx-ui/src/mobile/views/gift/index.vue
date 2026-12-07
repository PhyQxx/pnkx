<template>
    <div class="gift">
        <!-- 概览：基于当前已加载的想法 -->
        <div class="m-stat-bar gift__stat">
            <div class="m-stat-bar__item">
                <div class="m-stat-bar__value gift__stat-num">{{ openIdeas.length }}</div>
                <div class="m-stat-bar__label">进行中</div>
            </div>
            <div class="m-stat-bar__item">
                <div class="m-stat-bar__value gift__stat-num gift__stat-warn">{{ soonCount }}</div>
                <div class="m-stat-bar__label">30天内要送</div>
            </div>
            <div class="m-stat-bar__item">
                <div class="m-stat-bar__value gift__stat-num gift__stat-info">{{ budgetTotal === null ? '—' : plainAmount(budgetTotal) }}</div>
                <div class="m-stat-bar__label">预算合计（元）</div>
            </div>
        </div>

        <div v-if="loadError" class="gift__error">
            <span>{{ loadError }}</span>
            <van-button size="mini" type="primary" plain @click="onRefresh">重试</van-button>
        </div>

        <!-- 状态筛选 -->
        <van-tabs v-model:active="status" shrink sticky @change="onRefresh">
            <van-tab v-for="item in statusOptions" :key="item.value" :name="item.value" :title="item.label" />
        </van-tabs>

        <!-- 想法列表 -->
        <div class="m-pull">
            <van-pull-refresh v-model="refreshing" success-text="已刷新" @refresh="onRefresh">
                <van-list
                    v-model:loading="loading"
                    :finished="finished"
                    finished-text="没有更多了"
                    :immediate-check="false"
                    @load="onLoad"
                >
                    <van-swipe-cell v-for="idea in list" :key="idea.id">
                        <div class="m-card gift__item" @click="openForm(idea)">
                            <div class="gift__item-head">
                                <span class="gift__item-name">{{ idea.name }}</span>
                                <van-tag :type="tagType(idea.status)" plain>{{ giftStatusLabel(idea.status) }}</van-tag>
                            </div>
                            <div class="gift__item-meta">
                                <span>{{ idea.occurrenceDate }}</span>
                                <span class="gift__item-days" :class="countdownClass(idea.occurrenceDate)">{{ giftCountdown(idea.occurrenceDate) }}</span>
                            </div>
                            <div class="gift__item-tags">
                                <span v-if="idea.recipient" class="gift__tag">送 {{ idea.recipient }}</span>
                                <span v-if="idea.commemorationName" class="gift__tag">{{ idea.commemorationName }}</span>
                                <span v-if="idea.budgetAmount !== null && idea.budgetAmount !== undefined" class="gift__tag">预算 {{ plainAmount(idea.budgetAmount) }} 元</span>
                                <span v-if="idea.remark" class="gift__tag">{{ idea.remark }}</span>
                            </div>
                        </div>
                        <template #right>
                            <van-button v-if="nextGiftStatus(idea.status)" square type="primary" class="gift__swipe" @click="advance(idea)">
                                {{ giftStatusLabel(nextGiftStatus(idea.status)) }}
                            </van-button>
                            <van-button v-if="idea.commemorationId" square type="success" class="gift__swipe" @click="prepare(idea)">筹备</van-button>
                            <van-button square type="danger" text="删除" class="gift__swipe" @click="remove(idea)" />
                        </template>
                    </van-swipe-cell>
                </van-list>
                <div v-if="!loading && finished && list.length === 0" class="m-empty">
                    <div class="m-empty__icon">🎁</div>
                    <div class="m-empty__text">{{ status ? '当前状态下暂无礼物想法' : '还没有礼物想法，点击右下角添加' }}</div>
                    <van-button v-if="status" size="small" plain round type="primary" @click="status = ''; onRefresh()">查看全部</van-button>
                </div>
            </van-pull-refresh>
        </div>

        <button class="m-fab m-fab--no-tabbar" @click="openForm()">
            <van-icon name="plus" />
        </button>

        <!-- 新增/编辑 -->
        <van-popup :show="formOpen" position="bottom" round closeable teleport="body" class="gift-form-popup" @update:show="formOpen = $event">
            <div class="gift-form">
                <div class="gift-form__title">{{ form.id ? '编辑礼物想法' : '新增礼物想法' }}</div>
                <van-cell-group inset :border="false">
                    <van-field v-model="form.name" required label="礼物" placeholder="想送什么，如 羊绒围巾" maxlength="100" />
                    <van-field v-model="form.recipient" label="送给" placeholder="妈妈 / 她 / 同事（可选）" maxlength="50" />
                    <van-field
                        v-model="dayText"
                        label="纪念日"
                        placeholder="可选"
                        readonly
                        clickable
                        is-link
                        @click="dayPicker = true"
                    >
                        <template #button>
                            <van-button v-if="form.commemorationId" size="mini" plain @click.stop="clearDay">清除</van-button>
                        </template>
                    </van-field>
                    <van-field
                        v-model="form.occurrenceDate"
                        required
                        label="赠送日期"
                        placeholder="哪天送"
                        readonly
                        clickable
                        is-link
                        @click="openCalendar"
                    />
                    <van-field v-model="form.budgetAmount" type="number" label="预算（元）" placeholder="可选" />
                    <van-field v-model="form.remark" label="备注" type="textarea" rows="1" autosize maxlength="500" placeholder="颜色、尺码、在哪买…（可选）" />
                </van-cell-group>
                <div class="gift-form__actions">
                    <van-button block round type="primary" :loading="saving" @click="save">保存</van-button>
                </div>
            </div>
        </van-popup>

        <!-- 纪念日选择 -->
        <van-popup :show="dayPicker" position="bottom" round teleport="body" @update:show="dayPicker = $event">
            <van-picker title="关联纪念日" :columns="dayColumns" @confirm="onDayConfirm" @cancel="dayPicker = false" />
        </van-popup>

        <!-- 日期选择 -->
        <van-popup :show="calendar.show" position="bottom" round teleport="body" @update:show="calendar.show = $event">
            <van-date-picker
                title="赠送日期"
                v-model="calendar.dateParts"
                :min-date="minDate"
                :max-date="maxDate"
                :columns-type="['year', 'month', 'day']"
                @confirm="onDateConfirm"
                @cancel="calendar.show = false"
            />
        </van-popup>

        <!-- 标记已购买时可选关联一笔账单 -->
        <van-popup :show="recordOpen" position="bottom" round teleport="body" closeable class="gift-record-popup" @update:show="recordOpen = $event">
            <div class="gift-record">
                <div class="gift-record__title">关联记账单（可选）</div>
                <div class="gift-record__tip">填一笔账单的编号（# 后面的数字）把这笔开销关联上，不填也可以</div>
                <van-field v-model="recordId" type="digit" label="账单编号" placeholder="不关联" />
                <div class="gift-record__actions">
                    <van-button block round plain type="primary" @click="confirmAdvance(null)">不关联</van-button>
                    <van-button block round type="primary" :disabled="!recordId" @click="confirmAdvance(recordId)">关联</van-button>
                </div>
            </div>
        </van-popup>
    </div>
</template>

<script>
import {
    giftBudgetTotal,
    giftCountdown,
    giftStatusLabel,
    isGiftOpen,
    nextGiftStatus,
    nextOccurrence,
    plainAmount,
    suggestedDueDate
} from '@/utils/giftIdeas'
import { addGiftIdea, delGiftIdeas, listGiftIdeas, updateGiftIdea, updateGiftIdeaStatus } from '@/api/px/life/gift'
import { listDay } from '@/api/px/life/commemorationDay'
import { commitCommemorationPreparation, previewCommemorationPreparation } from '@/api/px/life/actionCenter'
import { closeToast, mConfirm, mError, mLoading, mSuccess, showToast } from '@/mobile/utils/ui'

function daysUntil(dateStr) {
    if (!dateStr) return null
    const target = new Date(String(dateStr).substring(0, 10) + 'T00:00:00')
    const now = new Date()
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    return Math.round((target - today) / 86400000)
}

export default {
    name: 'MGift',
    data() {
        return {
            status: '',
            statusOptions: [
                { value: '', label: '全部' },
                { value: 'idea', label: '想法' },
                { value: 'decided', label: '已定' },
                { value: 'purchased', label: '已购买' },
                { value: 'given', label: '已送出' }
            ],
            list: [],
            page: 1,
            pageSize: 20,
            total: 0,
            loading: false,
            finished: false,
            refreshing: false,
            loadError: '',
            days: [],
            formOpen: false,
            saving: false,
            form: this.emptyForm(),
            dayPicker: false,
            calendar: { show: false, dateParts: [] },
            minDate: new Date(new Date().getFullYear() - 1, 0, 1),
            maxDate: new Date(Date.now() + 10 * 365 * 24 * 3600 * 1000),
            recordOpen: false,
            recordId: '',
            pendingIdea: null
        }
    },
    computed: {
        openIdeas() {
            return this.list.filter(idea => isGiftOpen(idea.status))
        },
        soonCount() {
            return this.openIdeas.filter(idea => {
                const days = daysUntil(idea.occurrenceDate)
                return days !== null && days >= 0 && days <= 30
            }).length
        },
        budgetTotal() {
            return giftBudgetTotal(this.list)
        },
        dayColumns() {
            return this.days.map(day => ({ text: day.name, value: day.id }))
        },
        dayText() {
            const hit = this.days.find(day => String(day.id) === String(this.form.commemorationId))
            return hit ? hit.name : ''
        }
    },
    created() {
        this.loadDays()
        this.onRefresh()
    },
    methods: {
        plainAmount,
        giftCountdown,
        giftStatusLabel,
        isGiftOpen,
        nextGiftStatus,
        tagType(status) {
            return { idea: 'primary', decided: 'primary', purchased: 'warning', given: 'success' }[status] || 'default'
        },
        countdownClass(dateStr) {
            const days = daysUntil(dateStr)
            if (days === null) return ''
            if (days < 0) return 'gift__item-days--past'
            if (days <= 7) return 'gift__item-days--urgent'
            return days <= 30 ? 'gift__item-days--soon' : ''
        },
        loadDays() {
            listDay().then(res => {
                this.days = res.rows || []
            }).catch(() => {
                this.days = []
            })
        },
        onRefresh() {
            this.page = 1
            this.finished = false
            this.loading = true
            this.fetchPage(true)
        },
        async onLoad() {
            this.page += 1
            await this.fetchPage(false)
        },
        async fetchPage(reset) {
            this.loadError = ''
            try {
                const res = await listGiftIdeas({
                    pageNum: this.page,
                    pageSize: this.pageSize,
                    status: this.status || undefined
                })
                const rows = res.rows || []
                this.total = res.total || 0
                this.list = reset ? rows : this.list.concat(rows)
                this.loading = false
                this.refreshing = false
                if (this.list.length >= this.total) {
                    this.finished = true
                }
            } catch (e) {
                this.loading = false
                this.refreshing = false
                this.finished = true
                this.loadError = '礼物列表加载失败，请稍后重试'
                mError('加载失败')
            }
        },
        emptyForm() {
            return { id: null, name: '', recipient: '', commemorationId: null, occurrenceDate: '', budgetAmount: '', remark: '' }
        },
        openForm(idea) {
            this.form = idea
                ? {
                    id: idea.id,
                    name: idea.name,
                    recipient: idea.recipient || '',
                    commemorationId: idea.commemorationId || null,
                    occurrenceDate: idea.occurrenceDate,
                    budgetAmount: idea.budgetAmount === null || idea.budgetAmount === undefined ? '' : plainAmount(idea.budgetAmount),
                    remark: idea.remark || ''
                }
                : this.emptyForm()
            this.formOpen = true
        },
        onDayConfirm({ selectedOptions }) {
            const selected = selectedOptions && selectedOptions[0]
            if (selected) {
                this.form.commemorationId = selected.value
                // 每年重复的取下一次周年；一次性的取原日期（已过则不带出）
                const occurrence = nextOccurrence(this.days.find(day => String(day.id) === String(selected.value)))
                if (occurrence) this.form.occurrenceDate = occurrence
            }
            this.dayPicker = false
        },
        clearDay() {
            this.form.commemorationId = null
        },
        openCalendar() {
            // van-date-picker 列值为带前导零的字符串，如 ['2026','12','20']
            this.calendar.dateParts = this.form.occurrenceDate ? this.form.occurrenceDate.split('-') : []
            this.calendar.show = true
        },
        onDateConfirm({ selectedValues }) {
            this.form.occurrenceDate = selectedValues.join('-')
            this.calendar.show = false
        },
        async save() {
            const name = this.form.name.trim()
            if (!name) {
                showToast('请填写礼物名称')
                return
            }
            if (!this.form.occurrenceDate) {
                showToast('请选择赠送日期')
                return
            }
            if (this.form.budgetAmount !== '' && !/^\d+(\.\d{1,2})?$/.test(String(this.form.budgetAmount))) {
                showToast('预算需为非负数字，最多两位小数')
                return
            }
            const payload = {
                id: this.form.id,
                name,
                recipient: this.form.recipient.trim() || null,
                commemorationId: this.form.commemorationId || null,
                occurrenceDate: this.form.occurrenceDate,
                budgetAmount: this.form.budgetAmount === '' ? null : Number(this.form.budgetAmount),
                remark: this.form.remark.trim() || null
            }
            mLoading('保存中...')
            this.saving = true
            try {
                await (payload.id ? updateGiftIdea(payload) : addGiftIdea(payload))
                closeToast()
                mSuccess('保存成功')
                this.formOpen = false
                this.onRefresh()
            } catch (e) {
                closeToast()
                mError(e.msg || '保存失败')
            } finally {
                this.saving = false
            }
        },
        // 推进一步：到「已购买」时可选关联一笔账单
        async advance(idea) {
            const next = nextGiftStatus(idea.status)
            if (!next) return
            this.pendingIdea = { id: idea.id, status: next }
            if (next === 'purchased') {
                this.recordId = ''
                this.recordOpen = true
                return
            }
            await this.confirmAdvance(null)
        },
        async confirmAdvance(recordId) {
            const pending = this.pendingIdea
            if (!pending) return
            try {
                await updateGiftIdeaStatus(pending.id, { status: pending.status, bookkeepingRecordId: recordId })
                this.recordOpen = false
                this.pendingIdea = null
                mSuccess('已更新为「' + giftStatusLabel(pending.status) + '」')
                this.onRefresh()
            } catch (e) {
                mError(e.msg || '更新失败')
            }
        },
        // 转为筹备事项：复用纪念日筹备（预览后确认即创建准备待办）
        async prepare(idea) {
            const content = '准备礼物：' + idea.name + (idea.recipient ? '（送' + idea.recipient + '）' : '')
            try {
                const res = await previewCommemorationPreparation(idea.commemorationId, {
                    occurrenceDate: idea.occurrenceDate,
                    content,
                    dueDate: suggestedDueDate(idea.occurrenceDate)
                })
                const preview = res.data || {}
                await mConfirm('确认创建准备待办', (preview.content || content) + '，完成日期：' + preview.dueDate)
                await commitCommemorationPreparation({ previewId: preview.previewId })
                mSuccess('已创建准备待办')
            } catch (e) {
                if (e !== 'cancel' && e !== 'close') mError(e.msg || '创建准备待办失败')
            }
        },
        async remove(idea) {
            try {
                await mConfirm('提示', '确认删除「' + idea.name + '」？')
            } catch (e) {
                return
            }
            try {
                await delGiftIdeas(idea.id)
                mSuccess('删除成功')
                this.onRefresh()
            } catch (e) {
                mError(e.msg || '删除失败')
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.gift {
    padding-bottom: 96px;

    &__stat {
        padding: 12px 12px 6px;
    }

    .m-stat-bar .m-stat-bar__item .m-stat-bar__value.gift__stat-num {
        font-variant-numeric: tabular-nums;
        color: var(--pnkx-text);
    }

    .m-stat-bar .m-stat-bar__item .m-stat-bar__value.gift__stat-warn {
        color: var(--pnkx-warning);
    }

    .m-stat-bar .m-stat-bar__item .m-stat-bar__value.gift__stat-info {
        color: var(--pnkx-amount-expense);
    }

    &__error {
        margin: 8px 12px 0;
        padding: 10px 12px;
        border-radius: 10px;
        background: var(--pnkx-danger-soft);
        border: 1px solid var(--pnkx-danger);
        color: var(--pnkx-danger);
        font-size: 13px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
    }

    :deep(.van-tab) {
        min-height: 44px;
    }

    &__item {
        margin: 10px 12px;
        padding: 14px;
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border-soft);
        color: var(--pnkx-text);
    }

    &__item-head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__item-name {
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__item-meta {
        display: flex;
        align-items: center;
        gap: 10px;
        margin-top: 6px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;
    }

    &__item-days {
        &--soon { color: var(--pnkx-warning); font-weight: 600; }
        &--urgent { color: var(--pnkx-danger); font-weight: 600; }
        &--past { color: var(--pnkx-text-muted); }
    }

    &__item-tags {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        margin-top: 8px;
    }

    &__tag {
        padding: 2px 8px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 999px;
    }

    &__swipe {
        height: 100%;
    }
}

.gift-form,
.gift-record {
    padding: 20px 0 28px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text);

    &__title {
        font-size: 17px;
        font-weight: 600;
        color: var(--pnkx-text);
        text-align: center;
        margin-bottom: 14px;
    }

    &__tip {
        margin: 0 20px 8px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__actions {
        display: flex;
        gap: 12px;
        margin: 18px 20px 0;

        .van-button {
            min-height: 44px;
        }
    }
}

@media (min-width: 600px) {
    .gift :deep(.van-list) {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 12px;
        padding: 12px;
        align-items: start;

        .van-swipe-cell {
            min-width: 0;
        }

        .gift__item {
            margin: 0;
        }

        .van-list__loading,
        .van-list__finished-text,
        .van-list__error-text,
        .van-list__placeholder {
            grid-column: 1 / -1;
        }
    }
}
</style>

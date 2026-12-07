<template>
    <div class="bk-page">
        <div class="bk-layout">
            <div class="bk-layout__primary">
                <!-- 本月账单汇总头部（Direction C 高对比表面卡，避免亮蓝渐变低对比） -->
                <div class="bk-header m-section">
                    <div class="bk-header__card">
                        <div class="bk-header__top">
                            <div class="bk-header__month-nav">
                                <button type="button" class="bk-header__arrow" aria-label="上个月" @click="changeMonth(-1)">
                                    <van-icon name="arrow-left" />
                                </button>
                                <div class="bk-header__month">
                                    <span class="bk-header__month-num">{{ currentYear }}年{{ currentMonth }}月</span>
                                    <span class="bk-header__month-label">月度收支（不含转账）</span>
                                </div>
                                <button type="button" class="bk-header__arrow" aria-label="下个月" @click="changeMonth(1)">
                                    <van-icon name="arrow" />
                                </button>
                            </div>
                        </div>

                        <div v-if="summaryLoading" class="bk-header__skeleton">
                            <van-skeleton :row="2" />
                        </div>
                        <div v-else-if="loadError" class="bk-header__error">
                            <span>{{ loadError }}</span>
                            <van-button size="small" type="primary" plain @click="getMonthSummary">重试</van-button>
                        </div>
                        <div v-else class="bk-header__summary">
                            <div class="bk-header__summary-item">
                                <span class="bk-header__summary-label">支出</span>
                                <bookkeeping-amount class="bk-header__summary-value" :value="expenditure" type-difference="1" />
                            </div>
                            <div class="bk-header__summary-item">
                                <span class="bk-header__summary-label">收入</span>
                                <bookkeeping-amount class="bk-header__summary-value" :value="income" type-difference="0" />
                            </div>
                            <div class="bk-header__summary-item">
                                <span class="bk-header__summary-label">结余</span>
                                <bookkeeping-amount
                                    class="bk-header__summary-value"
                                    :value="Math.abs(balance)"
                                    :type-difference="balance > 0 ? '0' : (balance < 0 ? '1' : '3')"
                                />
                            </div>
                        </div>
                    </div>
                </div>

                <!-- 功能入口宫格 -->
                <div class="m-section bk-menu">
                    <div class="bk-menu__card" v-for="menu in menuList" :key="menu.id" @click="go(menu.path)">
                        <div class="bk-menu__icon" :class="'bk-menu__icon--' + menu.theme">
                            <van-icon :name="menu.icon" />
                        </div>
                        <div class="bk-menu__text">
                            <div class="bk-menu__name">{{ menu.name }}</div>
                            <div class="bk-menu__desc">{{ menu.desc }}</div>
                        </div>
                        <van-icon class="bk-menu__arrow" name="arrow" />
                    </div>
                </div>
            </div>

            <!-- 最近记录 -->
            <div class="m-section bk-recent">
                <div class="bk-recent__header">
                    <span class="m-section-title bk-recent__title">最近记录</span>
                    <button type="button" class="bk-recent__link" @click="go('/m/bookkeeping/record')">查看全部</button>
                </div>
                <div v-if="summaryLoading" class="m-card">
                    <van-skeleton :row="3" />
                </div>
                <div v-else-if="recentRecords.length > 0" class="bk-recent__list">
                    <record-card
                        v-for="record in recentRecords"
                        :key="record.id"
                        :record="record"
                        :subtitle="formatRecentTime(record.payTime)"
                        @click="handleEditRecord(record)"
                    />
                </div>
                <div v-else class="m-card m-empty bk-recent__empty">
                    <span>本月暂无记账记录</span>
                    <van-button size="small" type="primary" plain @click="go('/m/bookkeeping/record-add')">记一笔</van-button>
                </div>
            </div>
        </div>

        <!-- 记一笔 FAB -->
        <button class="m-fab m-fab--no-tabbar" aria-label="记一笔" @click="go('/m/bookkeeping/record-add')">
            <van-icon name="edit" />
        </button>
    </div>
</template>

<script>
import { listRecord } from '@/api/px/life/bookkeeping/record'
import { showToast } from '@/mobile/utils/ui'
import BookkeepingAmount from '@/components/BookkeepingAmount/index.vue'
import RecordCard from './components/RecordCard.vue'

export default {
    name: 'MBookkeeping',
    components: { BookkeepingAmount, RecordCard },
    data() {
        const now = new Date()
        return {
            currentDate: new Date(now.getFullYear(), now.getMonth(), 1),
            summaryLoading: false,
            loadError: '',
            expenditure: 0,
            income: 0,
            recentRecords: [],
            menuList: [
                {
                    id: 1,
                    name: '记一笔',
                    desc: '快速记账',
                    icon: 'edit',
                    theme: 'primary',
                    path: '/m/bookkeeping/record-add'
                },
                {
                    id: 2,
                    name: '账目清单',
                    desc: '查看流水',
                    icon: 'bars',
                    theme: 'success',
                    path: '/m/bookkeeping/record'
                },
                {
                    id: 3,
                    name: '账户管理',
                    desc: '资产统计',
                    icon: 'balance-o',
                    theme: 'warning',
                    path: '/m/bookkeeping/account'
                },
                {
                    id: 4,
                    name: '统计分析',
                    desc: '图表报表',
                    icon: 'chart-trending-o',
                    theme: 'purple',
                    path: '/m/bookkeeping/statistics'
                },
                {
                    id: 5,
                    name: '预算管理',
                    desc: '控制支出',
                    icon: 'flag-o',
                    theme: 'danger',
                    path: '/m/bookkeeping/budget'
                },
                {
                    id: 6,
                    name: '周期记账',
                    desc: '固定收支',
                    icon: 'replay',
                    theme: 'success',
                    path: '/m/bookkeeping/recurring'
                }
            ]
        }
    },
    computed: {
        currentYear() {
            return this.currentDate.getFullYear()
        },
        currentMonth() {
            return this.currentDate.getMonth() + 1
        },
        balance() {
            return Number((this.income - this.expenditure).toFixed(2))
        }
    },
    mounted() {
        this.getMonthSummary()
    },
    methods: {
        changeMonth(delta) {
            const next = new Date(this.currentDate.getFullYear(), this.currentDate.getMonth() + delta, 1)
            this.currentDate = next
            this.getMonthSummary()
        },
        getMonthSummary() {
            const year = this.currentDate.getFullYear()
            const month = String(this.currentDate.getMonth() + 1).padStart(2, '0')
            this.summaryLoading = true
            this.loadError = ''
            listRecord({ payTime: `${year}-${month}` }).then(res => {
                const rows = res.rows || []
                this.expenditure = this.arraySum(
                    rows.filter(r => r.typeObject && r.typeObject.typeDifference === '1'),
                    'money'
                )
                this.income = this.arraySum(
                    rows.filter(r => r.typeObject && r.typeObject.typeDifference === '0'),
                    'money'
                )
                this.recentRecords = rows.slice(0, 5)
            }).catch(err => {
                this.loadError = (err && err.message) || '账单汇总加载失败，请重试'
            }).finally(() => {
                this.summaryLoading = false
            })
        },
        go(path) {
            if (this.$router.resolve(path).matched.length > 0) {
                this.$router.push(path)
            } else {
                showToast('功能即将上线')
            }
        },
        formatRecentTime(payTime) {
            if (!payTime) return ''
            const d = new Date(payTime)
            const now = new Date()
            const diffDays = Math.floor((now.getTime() - d.getTime()) / (1000 * 60 * 60 * 24))
            if (diffDays === 0) return '今天'
            if (diffDays === 1) return '昨天'
            if (diffDays < 7) return diffDays + '天前'
            return `${d.getMonth() + 1}/${d.getDate()}`
        },
        handleEditRecord(record) {
            this.go(`/m/bookkeeping/record-add?recordId=${record.id}`)
        }
    }
}
</script>

<style lang="scss" scoped>
.bk-page {
    min-height: calc(100vh - 46px);
    padding-bottom: 80px;
    background: var(--pnkx-bg);
}

.bk-header {
    padding-bottom: 0;

    &__card {
        padding: 16px;
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: 16px;
        box-shadow: var(--pnkx-shadow-1);
    }

    &__top {
        margin-bottom: 14px;
    }

    &__month-nav {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__arrow {
        width: 44px;
        height: 44px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        font-size: 16px;
        cursor: pointer;

        &:active {
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }
    }

    &__month {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 2px;
    }

    &__month-num {
        font-size: 18px;
        font-weight: 700;
        color: var(--pnkx-text);
        font-variant-numeric: tabular-nums;
    }

    &__month-label {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__skeleton {
        padding: 8px 0;
    }

    &__error {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
        padding: 10px 12px;
        border-radius: 10px;
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
        font-size: 13px;
    }

    &__summary {
        display: grid;
        grid-template-columns: repeat(3, minmax(0, 1fr));
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 12px;
        padding: 12px 4px;
    }

    &__summary-item {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 4px;
        padding: 0 4px;
        border-right: 1px solid var(--pnkx-border);

        &:last-child {
            border-right: none;
        }
    }

    &__summary-label {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__summary-value {
        font-size: 14px;
        font-weight: 700;
        font-variant-numeric: tabular-nums;
        text-align: center;
        word-break: break-word;
    }
}

.bk-layout__primary {
    display: flex;
    flex-direction: column;
    gap: 12px;
}

@media (min-width: 600px) {
    .bk-header__summary-value {
        font-size: 13px;
    }
}

.bk-menu {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
    padding-bottom: 0;

    &__card {
        position: relative;
        display: flex;
        flex-direction: column;
        align-items: flex-start;
        padding: 14px;
        min-height: 88px;
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 14px;
        box-shadow: var(--pnkx-shadow-1);
        cursor: pointer;

        &:active {
            transform: scale(0.98);
        }
    }

    &__icon {
        width: 38px;
        height: 38px;
        border-radius: 11px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 18px;

        &--primary {
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }

        &--success {
            background: var(--pnkx-success-soft);
            color: var(--pnkx-success);
        }

        &--warning {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        &--danger {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }

        &--purple {
            background: var(--pnkx-info-soft);
            color: var(--pnkx-info);
        }
    }

    &__text {
        margin-top: 10px;
        display: flex;
        flex-direction: column;
    }

    &__name {
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
        line-height: 1.3;
    }

    &__desc {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        line-height: 1.3;
        margin-top: 2px;
    }

    &__arrow {
        position: absolute;
        top: 14px;
        right: 12px;
        font-size: 14px;
        color: var(--pnkx-text-muted);
    }
}

.bk-recent {
    padding-bottom: 0;

    &__header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        margin-bottom: 8px;
    }

    &__title {
        margin: 0;
    }

    &__link {
        min-height: 44px;
        padding: 0 8px;
        border: none;
        background: transparent;
        font-size: 13px;
        font-weight: 500;
        color: var(--pnkx-primary);
        cursor: pointer;
    }

    &__list {
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 12px;
        overflow: hidden;
    }

    &__empty {
        padding: 32px 16px;
    }
}
</style>

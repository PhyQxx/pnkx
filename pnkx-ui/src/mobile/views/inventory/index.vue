<template>
    <div class="inventory">
        <!-- 概览统计 -->
        <div class="m-stat-bar inventory__stat">
            <div
                class="m-stat-bar__item inventory__kpi"
                :class="{ 'is-active': expiryFlag === '' }"
                role="button"
                tabindex="0"
                :aria-pressed="String(expiryFlag === '')"
                @click="toggleFlag('')"
            >
                <div class="m-stat-bar__value">{{ overview.totalCount || 0 }}</div>
                <div class="m-stat-bar__label">全部物品</div>
            </div>
            <div
                class="m-stat-bar__item inventory__kpi"
                :class="{ 'is-active': expiryFlag === 'soon' }"
                role="button"
                tabindex="0"
                :aria-pressed="String(expiryFlag === 'soon')"
                @click="toggleFlag('soon')"
            >
                <div class="m-stat-bar__value inventory__stat-warn">{{ overview.expiring30Count || 0 }}</div>
                <div class="m-stat-bar__label">30天内到期</div>
            </div>
            <div
                class="m-stat-bar__item inventory__kpi"
                :class="{ 'is-active': expiryFlag === 'expired' }"
                role="button"
                tabindex="0"
                :aria-pressed="String(expiryFlag === 'expired')"
                @click="toggleFlag('expired')"
            >
                <div class="m-stat-bar__value inventory__stat-danger">{{ overview.expiredCount || 0 }}</div>
                <div class="m-stat-bar__label">已过期</div>
            </div>
            <div
                class="m-stat-bar__item inventory__kpi"
                :class="{ 'is-active': expiryFlag === 'low' }"
                role="button"
                tabindex="0"
                :aria-pressed="String(expiryFlag === 'low')"
                @click="toggleFlag('low')"
            >
                <div class="m-stat-bar__value inventory__stat-info">{{ overview.lowStockCount || 0 }}</div>
                <div class="m-stat-bar__label">库存不足</div>
            </div>
        </div>

        <!-- 搜索 -->
        <van-search v-model="keyword" placeholder="搜索物品名称/备注" @search="onRefresh" @clear="onRefresh" />

        <!-- 筛选 -->
        <van-dropdown-menu class="inventory__menu">
            <van-dropdown-item v-model="category" :options="categoryFilters" @change="onRefresh" />
            <van-dropdown-item v-model="location" :options="locationFilters" @change="onRefresh" />
            <van-dropdown-item v-model="expiryFlag" :options="flagOptions" @change="onRefresh" />
        </van-dropdown-menu>

        <!-- 列表 -->
        <div class="m-pull">
            <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
                <van-list
                    v-model:loading="loading"
                    :finished="finished"
                    finished-text="没有更多了"
                    :immediate-check="false"
                    @load="onLoad"
                >
                    <div
                        v-for="item in list"
                        :key="item.id"
                        class="m-card inventory__item"
                        @click="goDetail(item)"
                    >
                        <div class="inventory__item-head">
                            <span class="inventory__item-name">{{ item.name }}</span>
                            <span class="inventory__item-expiry" :class="expiryClass(item)">{{ expiryText(item) }}</span>
                        </div>
                        <div class="inventory__item-tags">
                            <span v-if="item.remark" class="inventory__tag">{{ item.remark }}</span>
                            <span v-if="categoryLabel(item.category)" class="inventory__tag">{{ categoryLabel(item.category) }}</span>
                            <span v-if="locationLabel(item.location)" class="inventory__tag">{{ locationLabel(item.location) }}</span>
                            <span v-if="isLowStock(item)" class="inventory__tag inventory__tag--low">库存不足</span>
                        </div>
                        <div class="inventory__item-foot">
                            <span>库存 <b>{{ plainNumber(item.currentStock) }}</b>{{ item.unit || '' }}</span>
                            <span v-if="item.expiryDate">保质期至 {{ formatDate(item.expiryDate) }}</span>
                        </div>
                        <div class="inventory__quick" @click.stop>
                            <button
                                type="button"
                                class="inventory__quick-btn"
                                :disabled="adjustingId === item.id || Number(item.currentStock) <= 0"
                                @click="quickAdjust(item, 'use')"
                            >
                                取用 -1
                            </button>
                            <button
                                type="button"
                                class="inventory__quick-btn inventory__quick-btn--primary"
                                :disabled="adjustingId === item.id"
                                @click="quickAdjust(item, 'purchase')"
                            >
                                补货 +1
                            </button>
                        </div>
                    </div>
                </van-list>
                <div v-if="loadError" class="m-empty">
                    <div>{{ loadError }}</div>
                    <van-button size="small" type="primary" plain @click="onRefresh">重试</van-button>
                </div>
                <div v-else-if="!loading && finished && list.length === 0" class="m-empty">
                    <div class="m-empty__icon">🧺</div>
                    <div class="m-empty__text">{{ hasActiveFilters ? '当前筛选条件下暂无物资' : '还没有库存物品，点击右下角添加' }}</div>
                    <van-button v-if="hasActiveFilters" size="small" type="primary" plain @click="resetFilters">清空筛选</van-button>
                </div>
            </van-pull-refresh>
        </div>

        <button class="m-fab m-fab--no-tabbar" @click="goAdd">＋</button>
    </div>
</template>

<script>
import { listInventory, inventoryOverview, addInventoryFlow } from '@/api/px/life/inventory'
import { plainNumber } from '@/utils/decimal'
import { getDicts } from '@/api/system/dict/data'
import { mError, mSuccess } from '@/mobile/utils/ui'

function daysUntil(dateStr) {
    if (!dateStr) return null
    const target = new Date(String(dateStr).substring(0, 10) + 'T00:00:00')
    const now = new Date()
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    return Math.floor((target - today) / 86400000)
}

export default {
    name: 'MInventory',
    data() {
        return {
            overview: {},
            keyword: '',
            category: '',
            location: '',
            expiryFlag: '',
            categoryOptions: [],
            locationOptions: [],
            flagOptions: [
                { value: '', text: '效期全部' },
                { value: 'soon', text: '30天内到期' },
                { value: 'expired', text: '已过期' },
                { value: 'low', text: '库存不足' }
            ],
            list: [],
            page: 1,
            pageSize: 20,
            total: 0,
            loading: false,
            loadError: '',
            adjustingId: null,
            finished: false,
            refreshing: false
        }
    },
    computed: {
        hasActiveFilters() {
            return Boolean(this.keyword || this.category || this.location || this.expiryFlag)
        },
        categoryFilters() {
            return [{ text: '全部分类', value: '' }, ...this.categoryOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))]
        },
        locationFilters() {
            return [{ text: '全部位置', value: '' }, ...this.locationOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))]
        }
    },
    created() {
        this.loadOptions()
        this.loadOverview()
        this.onRefresh()
    },
    methods: {
        plainNumber,
        // 两个字典独立加载：任一失败不影响另一个下拉
        async loadOptions() {
            try {
                const cate = await getDicts('px_inventory_category')
                this.categoryOptions = cate.data || []
            } catch (e) { /* ignore */ }
            try {
                const loc = await getDicts('px_inventory_location')
                this.locationOptions = loc.data || []
            } catch (e) { /* ignore */ }
        },
        async loadOverview() {
            try {
                const res = await inventoryOverview()
                this.overview = res.data || {}
            } catch (e) {
                this.overview = {}
            }
        },
        toggleFlag(flag) {
            this.expiryFlag = this.expiryFlag === flag ? '' : flag
            this.onRefresh()
        },
        resetFilters() {
            this.keyword = ''
            this.category = ''
            this.location = ''
            this.expiryFlag = ''
            this.onRefresh()
        },
        async quickAdjust(item, type) {
            if (this.adjustingId === item.id) return
            this.adjustingId = item.id
            try {
                await addInventoryFlow({ itemId: item.id, type, quantity: 1, remark: type === 'use' ? '快捷取用' : '快捷补货' })
                mSuccess(type === 'use' ? '已取用 1' : '已补货 1')
                this.onRefresh()
            } catch (e) {
                mError((e && e.msg) || '库存更新失败')
            } finally {
                this.adjustingId = null
            }
        },
        onRefresh() {
            this.page = 1
            this.finished = false
            this.loading = true
            this.loadError = ''
            this.loadOverview()
            this.fetchPage(true)
        },
        async onLoad() {
            this.page += 1
            await this.fetchPage(false)
        },
        async fetchPage(reset) {
            try {
                const res = await listInventory({
                    pageNum: this.page,
                    pageSize: this.pageSize,
                    keyword: this.keyword || undefined,
                    category: this.category || undefined,
                    location: this.location || undefined,
                    expiryFlag: this.expiryFlag || undefined
                })
                const rows = res.rows || []
                this.total = res.total || 0
                if (reset) {
                    this.list = rows
                } else {
                    this.list = this.list.concat(rows)
                }
                this.loading = false
                this.refreshing = false
                if (this.list.length >= this.total) {
                    this.finished = true
                }
            } catch (e) {
                this.loading = false
                this.refreshing = false
                this.finished = true
                this.loadError = '物资列表加载失败，请重试'
                mError('加载失败')
            }
        },
        categoryLabel(value) {
            const hit = this.categoryOptions.find(d => d.dictValue === String(value))
            return hit ? hit.dictLabel : ''
        },
        locationLabel(value) {
            const hit = this.locationOptions.find(d => d.dictValue === String(value))
            return hit ? hit.dictLabel : ''
        },
        isLowStock(item) {
            return Number(item.lowStockThreshold) > 0 && Number(item.currentStock) <= Number(item.lowStockThreshold)
        },
        daysLeft(item) {
            return daysUntil(item.expiryDate)
        },
        expiryClass(item) {
            const days = this.daysLeft(item)
            if (days === null) return ''
            if (days < 0) return 'inventory__item-expiry--danger'
            if (days <= 30) return 'inventory__item-expiry--warn'
            return 'inventory__item-expiry--ok'
        },
        expiryText(item) {
            const days = this.daysLeft(item)
            if (days === null) return '长期'
            if (days < 0) return '已过期' + -days + '天'
            if (days === 0) return '今天到期'
            return '剩 ' + days + ' 天'
        },
        formatDate(value) {
            return value ? String(value).substring(0, 10) : ''
        },
        goDetail(item) {
            this.$router.push('/m/inventory/detail?id=' + item.id)
        },
        goAdd() {
            this.$router.push('/m/inventory/add')
        }
    }
}
</script>

<style lang="scss" scoped>
.inventory {
    padding-bottom: 96px;

    &__stat {
        margin: 12px 12px 0;
    }

    &__kpi {
        min-height: 54px;
        cursor: pointer;
        transition: border-color 0.18s, box-shadow 0.18s, background-color 0.18s;

        &.is-active {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            box-shadow: 0 0 0 2px var(--pnkx-primary-soft);
        }

        .m-stat-bar__value {
            font-variant-numeric: tabular-nums;
        }
    }

    &__stat .m-stat-bar__item .m-stat-bar__value.inventory__stat-warn {
        color: var(--pnkx-warning);
    }

    &__stat .m-stat-bar__item .m-stat-bar__value.inventory__stat-danger {
        color: var(--pnkx-danger);
    }

    &__stat .m-stat-bar__item .m-stat-bar__value.inventory__stat-info {
        color: var(--pnkx-primary);
    }

    &__menu {
        border-radius: 8px;
        overflow: hidden;
    }

    &__item {
        margin: 10px 12px 0;
        padding: 12px;
        cursor: pointer;
    }

    &__item-head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__item-name {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__item-expiry {
        font-size: 12px;
        font-weight: 600;
        padding: 2px 8px;
        border-radius: 999px;
        white-space: nowrap;
        font-variant-numeric: tabular-nums;

        &--ok {
            background: var(--pnkx-success-soft);
            color: var(--pnkx-success);
        }

        &--warn {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        &--danger {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }
    }

    &__item-tags {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        margin-top: 8px;
    }

    &__tag {
        font-size: 11px;
        padding: 2px 8px;
        border-radius: 6px;
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);

        &--low {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
            font-weight: 600;
        }
    }

    &__item-foot {
        display: flex;
        flex-wrap: wrap;
        gap: 10px;
        margin-top: 8px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;

        b {
            color: var(--pnkx-primary);
        }
    }

    &__quick {
        display: flex;
        gap: 8px;
        margin-top: 10px;
        padding-top: 10px;
        border-top: 1px solid var(--pnkx-border-soft);
    }

    &__quick-btn {
        flex: 1;
        min-height: 44px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 13px;
        font-weight: 600;
        cursor: pointer;

        &--primary {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }

        &:disabled {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-text-muted);
            border-color: var(--pnkx-border-soft);
            cursor: not-allowed;
        }
    }
}
</style>

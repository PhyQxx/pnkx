<template>
    <div class="medicine">
        <!-- 概览统计 -->
        <div class="m-stat-bar medicine__stat">
            <div class="m-stat-bar__item" @click="toggleFlag('')">
                <div class="m-stat-bar__value">{{ overview.totalCount || 0 }}</div>
                <div class="m-stat-bar__label">全部药品</div>
            </div>
            <div class="m-stat-bar__item" @click="toggleFlag('soon')">
                <div class="m-stat-bar__value medicine__stat-warn">{{ overview.expiring30Count || 0 }}</div>
                <div class="m-stat-bar__label">30天内过期</div>
            </div>
            <div class="m-stat-bar__item" @click="toggleFlag('expired')">
                <div class="m-stat-bar__value medicine__stat-danger">{{ overview.expiredCount || 0 }}</div>
                <div class="m-stat-bar__label">已过期</div>
            </div>
            <div class="m-stat-bar__item" @click="toggleFlag('low')">
                <div class="m-stat-bar__value medicine__stat-info">{{ overview.lowStockCount || 0 }}</div>
                <div class="m-stat-bar__label">库存不足</div>
            </div>
        </div>

        <!-- 搜索 -->
        <van-search v-model="keyword" placeholder="搜索药品名称/条码/批准文号" @search="onRefresh" @clear="onRefresh" />

        <!-- 筛选 -->
        <van-dropdown-menu class="medicine__menu">
            <van-dropdown-item v-model="category" :options="categoryFilters" @change="onRefresh" />
            <van-dropdown-item v-model="location" :options="locationFilters" @change="onRefresh" />
            <van-dropdown-item v-model="ownerUserId" :options="ownerFilters" @change="onRefresh" />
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
                        class="m-card medicine__item"
                        @click="goDetail(item)"
                    >
                        <div class="medicine__item-head">
                            <span class="medicine__item-name">{{ item.name }}</span>
                            <span class="medicine__item-expiry" :class="expiryClass(item)">{{ expiryText(item) }}</span>
                        </div>
                        <div class="medicine__item-tags">
                            <span v-if="item.spec" class="medicine__tag">{{ item.spec }}</span>
                            <span v-if="categoryLabel(item.category)" class="medicine__tag">{{ categoryLabel(item.category) }}</span>
                            <span v-if="locationLabel(item.location)" class="medicine__tag">{{ locationLabel(item.location) }}</span>
                            <span v-if="isLowStock(item)" class="medicine__tag medicine__tag--low">库存不足</span>
                        </div>
                        <div class="medicine__item-foot">
                            <span>库存 <b>{{ item.currentStock }}</b>{{ item.unit || '' }}</span>
                            <span v-if="item.expiryDate">效期至 {{ formatDate(item.expiryDate) }}</span>
                            <span v-if="item.ownerUserName">{{ item.ownerUserName }}</span>
                        </div>
                    </div>
                </van-list>
                <div v-if="!loading && finished && list.length === 0" class="m-empty">
                    <div class="m-empty__icon">💊</div>
                    <div class="m-empty__text">还没有药品，点击右下角添加</div>
                </div>
            </van-pull-refresh>
        </div>

        <button class="m-fab m-fab--no-tabbar" @click="goAdd">＋</button>
    </div>
</template>

<script>
import { listMedicine, medicineOverview, listMembers } from '@/api/px/life/medicine'
import { getDicts } from '@/api/system/dict/data'
import { mError } from '@/mobile/utils/ui'

function daysUntil(dateStr) {
    if (!dateStr) return null
    const target = new Date(String(dateStr).substring(0, 10) + 'T00:00:00')
    const now = new Date()
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    return Math.floor((target - today) / 86400000)
}

export default {
    name: 'MMedicine',
    data() {
        return {
            overview: {},
            keyword: '',
            category: '',
            location: '',
            ownerUserId: '',
            expiryFlag: '',
            categoryOptions: [],
            locationOptions: [],
            members: [],
            flagOptions: [
                { value: '', text: '效期全部' },
                { value: 'soon', text: '90天内过期' },
                { value: 'expired', text: '已过期' },
                { value: 'low', text: '库存不足' }
            ],
            list: [],
            page: 1,
            pageSize: 20,
            total: 0,
            loading: false,
            finished: false,
            refreshing: false
        }
    },
    computed: {
        categoryFilters() {
            return [{ text: '全部分类', value: '' }, ...this.categoryOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))]
        },
        locationFilters() {
            return [{ text: '全部位置', value: '' }, ...this.locationOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))]
        },
        ownerFilters() {
            return [
                { text: '全部成员', value: '' },
                ...this.members.map(m => ({ text: m.nickName, value: String(m.userId) }))
            ]
        }
    },
    created() {
        this.loadOptions()
        this.loadOverview()
        this.onRefresh()
    },
    methods: {
        // 字典与成员独立加载：任一失败不影响其他下拉
        async loadOptions() {
            try {
                const cate = await getDicts('px_medicine_category')
                this.categoryOptions = cate.data || []
            } catch (e) { /* ignore */ }
            try {
                const loc = await getDicts('px_medicine_location')
                this.locationOptions = loc.data || []
            } catch (e) { /* ignore */ }
            try {
                const members = await listMembers()
                this.members = members.data || []
            } catch (e) { /* ignore */ }
        },
        async loadOverview() {
            try {
                const res = await medicineOverview()
                this.overview = res.data || {}
            } catch (e) {
                this.overview = {}
            }
        },
        toggleFlag(flag) {
            this.expiryFlag = this.expiryFlag === flag ? '' : flag
            this.onRefresh()
        },
        onRefresh() {
            this.page = 1
            this.finished = false
            this.loading = true
            this.loadOverview()
            this.fetchPage(true)
        },
        async onLoad() {
            this.page += 1
            await this.fetchPage(false)
        },
        async fetchPage(reset) {
            try {
                const res = await listMedicine({
                    pageNum: this.page,
                    pageSize: this.pageSize,
                    keyword: this.keyword || undefined,
                    category: this.category || undefined,
                    location: this.location || undefined,
                    ownerUserId: this.ownerUserId || undefined,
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
            return item.lowStockThreshold > 0 && item.currentStock <= item.lowStockThreshold
        },
        daysLeft(item) {
            return daysUntil(item.expiryDate)
        },
        expiryClass(item) {
            const days = this.daysLeft(item)
            if (days === null) return ''
            if (days < 0) return 'medicine__item-expiry--danger'
            if (days <= 30) return 'medicine__item-expiry--warn'
            return 'medicine__item-expiry--ok'
        },
        expiryText(item) {
            const days = this.daysLeft(item)
            if (days === null) return '无效期'
            if (days < 0) return '已过期' + -days + '天'
            if (days === 0) return '今天到期'
            return '剩 ' + days + ' 天'
        },
        formatDate(value) {
            return value ? String(value).substring(0, 10) : ''
        },
        goDetail(item) {
            this.$router.push('/m/medicine/detail?id=' + item.id)
        },
        goAdd() {
            this.$router.push('/m/medicine/add')
        }
    }
}
</script>

<style lang="scss" scoped>
.medicine {
    padding-bottom: 96px;

    &__stat {
        margin: 12px 12px 0;
    }

    &__stat-warn {
        color: #ff976a;
    }

    &__stat-danger {
        color: #ee0a24;
    }

    &__stat-info {
        color: #1989fa;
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
    }

    &__item-name {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text-primary, #323233);
    }

    &__item-expiry {
        font-size: 12px;
        font-weight: 600;

        &--ok {
            color: #07c160;
        }

        &--warn {
            color: #ff976a;
        }

        &--danger {
            color: #ee0a24;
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
        border-radius: 4px;
        background: var(--pnkx-bg-secondary, #f2f3f5);
        color: var(--pnkx-text-secondary, #646566);

        &--low {
            background: rgba(25, 137, 250, 0.1);
            color: #1989fa;
        }
    }

    &__item-foot {
        display: flex;
        flex-wrap: wrap;
        gap: 10px;
        margin-top: 8px;
        font-size: 12px;
        color: var(--pnkx-text-muted, #969799);

        b {
            color: #1989fa;
        }
    }
}
</style>

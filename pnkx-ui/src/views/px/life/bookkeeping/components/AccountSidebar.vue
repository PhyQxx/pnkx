<!--
 * @Author: PHY
 * @Description: 记账账户页左侧边栏（资产总览/账户类型列表）—— 从 account.vue 拆出
-->
<template>
    <aside class="sidebar" :class="{ 'sidebar--narrow': isNarrow }">
        <!-- 总览区域 -->
        <div class="overview-section">
            <div class="overview-item">
                <span class="overview-label">总资产</span>
                <span class="overview-value income">{{ moneyFilter(all.money) }}</span>
            </div>
            <div class="overview-divider"/>
            <div class="overview-item">
                <span class="overview-label">总负债</span>
                <span class="overview-value expenditure">{{ moneyFilter(all.debt) }}</span>
            </div>
            <div class="overview-divider"/>
            <div class="overview-item">
                <span class="overview-label">净资产</span>
                <span class="overview-value">{{ moneyFilter(all.money - all.debt) }}</span>
            </div>
        </div>

        <!-- 账户类型列表 -->
        <div ref="typeListRef" v-loading="listLoading" class="type-list">
            <div v-if="listError" class="empty-state">
                <p>{{ listError }}</p>
                <el-button size="small" type="primary" plain @click="$emit('retry')">重试</el-button>
            </div>
            <div v-else-if="accountTypeList.length < 1" class="empty-state">
                <svg-icon icon-class="账本" class="empty-icon"/>
                <p>暂无账户类型</p>
            </div>

            <transition-group v-else name="item-list" tag="div" class="type-items">
                <div
                    v-for="(item, index) in accountTypeList"
                    :key="item.dictCode"
                    :data-type-code="String(item.dictCode)"
                    tabindex="-1"
                    class="type-card"
                    :class="{ active: item.isActive }"
                    :style="{ animationDelay: `${index * 0.03}s` }"
                    @click="$emit('select', item)"
                    @contextmenu.prevent.stop="$emit('contextmenu', $event, null)"
                >
                    <div class="card-icon-wrapper">
                        <svg-icon :icon-class="item.remark" class="card-icon"/>
                    </div>
                    <div class="card-info">
                        <div class="card-name">{{ item.dictLabel }}</div>
                    </div>
                </div>
            </transition-group>
        </div>
    </aside>
</template>

<script>
export default {
    name: 'AccountSidebar',
    emits: ['select', 'contextmenu', 'retry'],
    props: {
        // 总资产/总负债
        all: { type: Object, required: true },
        accountTypeList: { type: Array, default: () => [] },
        listLoading: { type: Boolean, default: false },
        listError: { type: String, default: '' },
        isNarrow: { type: Boolean, default: false }
    },
    methods: {
        getScrollTop() {
            return this.$refs.typeListRef ? this.$refs.typeListRef.scrollTop : 0
        },
        restoreScroll(scrollTop, dictCode) {
            const el = this.$refs.typeListRef
            if (!el) return
            el.scrollTop = scrollTop || 0
            if (dictCode != null) {
                const card = el.querySelector(`[data-type-code="${dictCode}"]`)
                if (card) card.focus({ preventScroll: true })
            }
        }
    }
}
</script>

<style lang="scss" scoped>
$bk-red: $theme-bookkeeping-red;
$bk-green: $theme-bookkeeping-green;

.sidebar {
    width: 320px;
    background: var(--pnkx-surface);
    border-right: 1px solid var(--pnkx-border);
    display: flex;
    flex-direction: column;
    box-shadow: var(--pnkx-shadow-1);
    position: relative;
    z-index: 10;

    &--narrow {
        width: 100%;
        border-right: none;
    }
}

// 总览区域
.overview-section {
    padding: 16px 12px;
    border-bottom: 1px solid var(--border-primary);
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 6px;

    .overview-item {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 4px;

        .overview-label {
            font-size: var(--text-xs);
            color: var(--text-secondary);
            font-weight: var(--font-medium);
        }

        .overview-value {
            font-size: 15px;
            font-weight: var(--font-bold);
            color: var(--text-primary);
            font-variant-numeric: tabular-nums;
            white-space: nowrap;

            &.income {
                color: var(--pnkx-amount-income);
            }

            &.expenditure {
                color: var(--pnkx-amount-expense);
            }
        }
    }

    .overview-divider {
        width: 1px;
        height: 32px;
        background: var(--border-primary);
    }
}

// 账户类型列表
.type-list {
    flex: 1;
    overflow-y: auto;
    padding: var(--space-4);

    &::-webkit-scrollbar {
        width: 6px;
    }

    &::-webkit-scrollbar-track {
        background: transparent;
    }

    &::-webkit-scrollbar-thumb {
        background: var(--color-slate-300);
        border-radius: 3px;

        &:hover {
            background: var(--color-slate-400);
        }
    }
}

.type-items {
    display: flex;
    flex-direction: column;
    gap: var(--space-2);
}

.type-card {
    display: flex;
    align-items: center;
    padding: 14px var(--space-4);
    background: var(--bg-card);
    border-radius: var(--radius-lg);
    cursor: pointer;
    transition: all var(--duration-normal) var(--ease-default);
    box-shadow: var(--shadow-sm);
    border-left: 3px solid transparent;
    animation: fadeSlideIn 0.4s ease forwards;
    opacity: 0;

    &.active {
        background: var(--bg-selected);
        border-left-color: var(--color-primary);
    }

    &:hover {
        transform: translateX(4px);
        box-shadow: var(--shadow-md);
        background: var(--bg-hover);
    }

    .card-icon-wrapper {
        width: 40px;
        height: 40px;
        display: flex;
        align-items: center;
        justify-content: center;
        background: var(--pnkx-primary-soft);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--radius-md);
        margin-right: var(--space-3);
        flex-shrink: 0;

        .card-icon {
            font-size: var(--text-2xl);
            color: var(--pnkx-primary);
        }
    }

    .card-info {
        flex: 1;
        min-width: 0;

        .card-name {
            font-size: var(--text-base);
            font-weight: var(--font-medium);
            color: var(--text-primary);
        }
    }
}

.empty-state {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    height: 100%;
    color: var(--text-tertiary);

    .empty-icon {
        font-size: 64px;
        opacity: 0.3;
        margin-bottom: var(--space-4);
    }

    p {
        margin: var(--space-1) 0;
    }
}

@keyframes fadeSlideIn {
    from {
        opacity: 0;
        transform: translateY(10px);
    }
    to {
        opacity: 1;
        transform: translateY(0);
    }
}
</style>

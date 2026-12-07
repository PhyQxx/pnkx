<!--
 * @Author: PHY
 * @Description: 记账分类详情面板（头部/累计统计/备注）—— 从 classification.vue 拆出
-->
<template>
    <main v-loading="loading" class="detail-area">
        <div v-if="showBack" class="narrow-back-bar">
            <el-button size="small" icon="ArrowLeft" class="back-list-btn" @click="$emit('back-to-list')">
                返回分类列表
            </el-button>
        </div>

        <!-- 空状态 -->
        <div v-if="!active" class="empty-detail">
            <svg-icon icon-class="账本" class="empty-detail-icon"/>
            <p>选择一个分类查看详情</p>
        </div>

        <!-- 分类详情 -->
        <div v-else class="item-detail">
            <div class="detail-header">
                <div class="detail-icon-wrapper" :class="typeDifference === '0' ? 'is-income' : 'is-expense'">
                    <svg-icon :icon-class="active.typeIcon || '账本'" class="detail-icon"/>
                </div>
                <div class="detail-title-section">
                    <h2 class="detail-name">{{ active.typeName }}</h2>
                    <div class="detail-meta">
                        <span class="meta-tag" :class="typeDifference === '0' ? 'is-income' : 'is-expense'">
                            {{ typeDifference === '1' ? '支出' : '收入' }}
                        </span>
                        <span class="meta-level">{{ active.typeLevel === '0' ? '一级分类' : '二级分类' }}</span>
                    </div>
                </div>
                <div class="detail-actions">
                    <el-button type="primary" size="small" @click="$emit('edit')">
                        <svg-icon icon-class="编辑" class="action-icon"/>
                        编辑
                    </el-button>
                    <el-button type="danger" size="small" @click="$emit('delete')">
                        <svg-icon icon-class="删除" class="action-icon"/>
                        删除
                    </el-button>
                </div>
            </div>

            <div class="detail-body">
                <div class="detail-stats-card" :class="typeDifference === '0' ? 'is-income' : 'is-expense'">
                    <div class="stats-label">累计统计</div>
                    <div class="stats-value">
                        {{ moneyFilter(active.statistics) }}<span class="stats-unit">元</span>
                    </div>
                </div>

                <div v-if="active.remark" class="detail-remark">
                    <h4>备注</h4>
                    <p>{{ active.remark }}</p>
                </div>
            </div>
        </div>
    </main>
</template>

<script>
export default {
    name: 'ClassificationDetailPanel',
    emits: ['edit', 'delete', 'back-to-list'],
    props: {
        // 当前选中分类（null 显示空状态）
        active: { type: Object, default: null },
        // 当前类型：1 支出 / 0 收入
        typeDifference: { type: String, default: '1' },
        loading: { type: Boolean, default: false },
        showBack: { type: Boolean, default: false }
    }
}
</script>

<style lang="scss" scoped>
.detail-area {
    flex: 1;
    display: flex;
    flex-direction: column;
    overflow: hidden;
}

.empty-detail {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    color: var(--text-tertiary);

    .empty-detail-icon {
        font-size: 80px;
        opacity: 0.2;
        margin-bottom: var(--space-5);
    }

    p {
        font-size: var(--text-lg);
    }
}

.item-detail {
    flex: 1;
    display: flex;
    flex-direction: column;
    overflow-y: auto;
}

.narrow-back-bar {
    padding: 10px 16px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);
}

.detail-header {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: var(--space-4);
    padding: 24px var(--space-6) 18px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);

    .detail-icon-wrapper {
        width: 52px;
        height: 52px;
        display: flex;
        align-items: center;
        justify-content: center;
        background: var(--pnkx-danger-soft);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--radius-lg);
        flex-shrink: 0;

        .detail-icon {
            font-size: 26px;
            color: var(--pnkx-amount-expense);
        }

        &.is-income {
            background: var(--pnkx-success-soft);

            .detail-icon {
                color: var(--pnkx-amount-income);
            }
        }
    }

    .detail-title-section {
        flex: 1;
        min-width: 0;

        .detail-name {
            font-size: var(--text-2xl);
            font-weight: var(--font-semibold);
            color: var(--pnkx-text);
            margin: 0 0 var(--space-2) 0;
        }

        .detail-meta {
            display: flex;
            gap: var(--space-2);

            .meta-tag, .meta-level {
                font-size: var(--text-xs);
                padding: 2px 10px;
                border-radius: var(--radius-full);
                background: var(--pnkx-surface-muted);
                color: var(--pnkx-text-secondary);
            }

            .meta-tag.is-income {
                background: var(--pnkx-success-soft);
                color: var(--pnkx-amount-income);
            }

            .meta-tag.is-expense {
                background: var(--pnkx-danger-soft);
                color: var(--pnkx-amount-expense);
            }
        }
    }

    .detail-actions {
        display: flex;
        gap: var(--space-2);
        flex-shrink: 0;

        .el-button {
            border-radius: var(--radius-sm);
            transition: all var(--duration-fast) var(--ease-default);

            .action-icon {
                font-size: var(--text-base);
                margin-right: var(--space-1);
            }
        }
    }
}

.detail-body {
    padding: var(--space-6) var(--space-8);
}

.detail-stats-card {
    padding: var(--space-6);
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg, 12px);
    box-shadow: var(--pnkx-shadow-1);
    text-align: center;
    margin-bottom: var(--space-6);

    .stats-label {
        font-size: var(--text-sm);
        color: var(--pnkx-text-secondary);
        margin-bottom: var(--space-2);
    }

    .stats-value {
        font-size: 34px;
        font-weight: var(--font-bold);
        color: var(--pnkx-amount-expense);
        font-variant-numeric: tabular-nums;

        .stats-unit {
            font-size: var(--text-base);
            font-weight: var(--font-normal);
            margin-left: var(--space-1);
            color: var(--pnkx-text-secondary);
        }
    }

    &.is-income .stats-value {
        color: var(--pnkx-amount-income);
    }
}

.detail-remark {
    padding: var(--space-5) var(--space-6);
    background: var(--bg-card);
    border-radius: var(--radius-lg);
    box-shadow: var(--shadow-sm);

    h4 {
        font-size: var(--text-base);
        font-weight: var(--font-medium);
        color: var(--text-secondary);
        margin: 0 0 var(--space-2) 0;
    }

    p {
        font-size: var(--text-base);
        color: var(--text-primary);
        line-height: var(--leading-relaxed);
        margin: 0;
        white-space: pre-wrap;
    }
}
</style>

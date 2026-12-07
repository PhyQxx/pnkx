<!--
 * @Author: PHY
 * @Description: 日记详情面板（头部信息/正文渲染/编辑删除入口）—— 从 index.vue 拆出
-->
<template>
    <main v-loading="loading" class="detail-area">
        <div v-if="showBack" class="mobile-back-bar">
            <button type="button" class="detail-back-btn" @click="$emit('back')">
                <svg-icon icon-class="back"/>
                <span>返回日记列表</span>
            </button>
            <span class="back-hint">返回后恢复原搜索词、滚动与焦点</span>
        </div>

        <div v-if="detailError" class="detail-state-wrap">
            <div class="pnkx-state-panel" :class="detailForbidden ? 'pnkx-state-panel--warning' : 'pnkx-state-panel--error'">
                <h2 class="pnkx-state-panel__title">{{ detailError }}</h2>
                <p class="pnkx-state-panel__desc">
                    {{ detailForbidden ? '当前账号仅具备受限读取权限，已隐藏正文与写操作。' : '请稍后重试，或返回日记列表继续浏览。' }}
                </p>
                <div class="pnkx-state-panel__actions">
                    <el-button v-if="!detailForbidden" type="primary" @click="$emit('retry')">重试</el-button>
                    <el-button v-if="showBack" @click="$emit('back')">返回日记列表</el-button>
                </div>
            </div>
        </div>

        <!-- 空状态 -->
        <div v-else-if="!active" class="empty-detail">
            <svg-icon icon-class="备注" class="empty-detail-icon"/>
            <p>选择一条日记查看详情</p>
        </div>

        <!-- 日记详情 -->
        <div v-else class="diary-detail">
            <!-- 头部信息 -->
            <div class="detail-header">
                <div class="detail-icon-wrapper">
                    <svg-icon :icon-class="active.mood || '备注'" class="detail-icon"/>
                </div>
                <div class="detail-title-section">
                    <h2 class="detail-date pnkx-tabular">{{ active.date }}</h2>
                    <div class="detail-tags">
                        <span v-if="active.mood" class="tag mood-tag">
                            <svg-icon :icon-class="active.mood" class="tag-icon"/>
                            心情
                        </span>
                        <span v-if="active.weather" class="tag weather-tag">
                            <svg-icon :icon-class="active.weather" class="tag-icon"/>
                            天气
                        </span>
                    </div>
                </div>
                <div v-if="canEdit || canDelete" class="detail-actions">
                    <el-button v-if="canEdit" type="primary" size="small" @click="$emit('edit')">
                        <svg-icon icon-class="编辑" class="action-icon"/>
                        编辑
                    </el-button>
                    <el-button v-if="canDelete" type="danger" size="small" @click="$emit('delete')">
                        <svg-icon icon-class="删除" class="action-icon"/>
                        删除
                    </el-button>
                </div>
            </div>

            <!-- 日记内容 -->
            <div class="detail-body">
                <div class="detail-content" v-html="sanitizeHtml(active.content)"/>
            </div>
        </div>
    </main>
</template>

<script>
import { sanitizeHtml } from '@/utils/sanitizeHtml'

export default {
    name: 'DiaryDetailPanel',
    emits: ['edit', 'delete', 'back', 'retry'],
    props: {
        // 当前选中日记（null 显示空状态）
        active: { type: Object, default: null },
        loading: { type: Boolean, default: false },
        detailError: { type: String, default: '' },
        detailForbidden: { type: Boolean, default: false },
        canEdit: { type: Boolean, default: true },
        canDelete: { type: Boolean, default: true },
        showBack: { type: Boolean, default: false }
    },
    methods: {
        sanitizeHtml
    }
}
</script>

<style lang="scss" scoped>
.detail-area {
    flex: 1;
    display: flex;
    flex-direction: column;
    overflow: hidden;
    background: var(--pnkx-bg);
}

.mobile-back-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 10px 16px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);

    .detail-back-btn {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        min-height: 36px;
        padding: 4px 10px;
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-md);
        background: var(--pnkx-surface);
        color: var(--pnkx-primary);
        font-size: 13px;
        font-weight: 600;
        cursor: pointer;

        &:hover {
            background: var(--pnkx-primary-soft);
            border-color: var(--pnkx-primary);
        }
    }

    .back-hint {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }
}

.detail-state-wrap {
    padding: 24px;
}

.empty-detail {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    color: var(--pnkx-text-secondary);

    .empty-detail-icon {
        font-size: 64px;
        opacity: 0.25;
        margin-bottom: 14px;
    }

    p {
        font-size: 14px;
    }
}

// 日记详情
.diary-detail {
    flex: 1;
    display: flex;
    flex-direction: column;
    overflow-y: auto;
}

.detail-header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 16px;
    padding: 20px 24px;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);

    .detail-icon-wrapper {
        width: 48px;
        height: 48px;
        display: flex;
        align-items: center;
        justify-content: center;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        border-radius: var(--pnkx-radius-lg);
        flex-shrink: 0;

        .detail-icon {
            font-size: 24px;
            color: currentColor;
        }
    }

    .detail-title-section {
        flex: 1;
        min-width: 140px;

        .detail-date {
            font-size: 18px;
            font-weight: 650;
            color: var(--pnkx-text);
            margin: 0 0 6px 0;
        }

        .detail-tags {
            display: flex;
            flex-wrap: wrap;
            gap: 8px;

            .tag {
                display: inline-flex;
                align-items: center;
                gap: 4px;
                padding: 2px 10px;
                border-radius: 6px;
                font-size: 12px;
                font-weight: 600;

                .tag-icon {
                    font-size: 14px;
                }

                &.mood-tag {
                    background: var(--pnkx-primary-soft);
                    color: var(--pnkx-primary);
                }

                &.weather-tag {
                    background: var(--pnkx-surface-muted);
                    color: var(--pnkx-text-secondary);
                    border: 1px solid var(--pnkx-border);
                }
            }
        }
    }

    .detail-actions {
        display: flex;
        gap: 8px;
        flex-shrink: 0;

        .el-button {
            border-radius: var(--pnkx-radius-md);

            .action-icon {
                font-size: 13px;
                margin-right: 4px;
            }
        }
    }
}

.detail-body {
    flex: 1;
    padding: 24px;

    .detail-content {
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        padding: 24px;
        line-height: 1.8;
        color: var(--pnkx-text);
        font-size: 15px;
        min-height: 260px;

        ::v-deep img {
            max-width: 100%;
            border-radius: var(--pnkx-radius-md);
        }
    }
}

@media (max-width: 991.98px) {
    .detail-header {
        padding: 16px;
    }

    .detail-body {
        padding: 16px;

        .detail-content {
            padding: 18px;
        }
    }
}
</style>

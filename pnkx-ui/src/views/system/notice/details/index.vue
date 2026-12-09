<template>
    <div class="app-container notice-detail-page">
        <div class="notice-shell" v-loading="loading">
            <div class="notice-toolbar">
                <el-button v-if="fromWorkbench" size="small" icon="ArrowLeft" @click="$router.back()">返回工作台</el-button>
                <el-button v-else size="small" icon="ArrowLeft" @click="goBackList">
                    {{ parentList ? '返回公告列表' : '返回工作台' }}
                </el-button>
            </div>

            <el-alert
                v-if="loadError"
                :title="loadError"
                type="error"
                show-icon
                :closable="false"
                class="pnkx-state-banner"
            >
                <template #default>
                    <el-button size="small" type="primary" plain @click="getNotice">重试加载</el-button>
                </template>
            </el-alert>

            <article v-if="parentList && !loadError" class="notice-article">
                <h1 class="notice-title">{{ notice.noticeTitle || '公告详情' }}</h1>
                <div class="notice-meta">
                    <span class="notice-meta__item">{{ notice.author || notice.createBy || '系统管理员' }}</span>
                    <span class="notice-meta__dot">·</span>
                    <span class="notice-meta__item is-mono">{{ notice.createTime || '-' }}</span>
                    <el-tag
                        v-if="notice.noticeType"
                        class="notice-type"
                        size="small"
                        :type="dictValueToTagType(notice.noticeType)"
                    >
                        {{ getDictOne(notice.noticeType, typeOptions) || '公告' }}
                    </el-tag>
                </div>
                <div class="notice-content markdown-body" v-html="sanitizeHtml(notice.noticeContent || '')"></div>
                <div class="notice-comments">
                    <admin-message-board :articleId="notice.noticeId" messageType="6"/>
                </div>
            </article>
        </div>
    </div>
</template>

<script>
import { getNotice } from '@/api/system/notice'
import { sanitizeHtml } from '@/utils/sanitizeHtml'
import { getDicts } from '@/api/system/dict/data'
import { getWorkbenchMenus, isWorkbenchReturn, markWorkbenchChanged } from '@/views/homepage/workbench/routes'

export default {
    name: 'Noticedetail',
    data() {
        return {
            id: this.$route.query.noticeId,
            loading: false,
            loadError: '',
            notice: {},
            typeOptions: []
        }
    },
    computed: {
        parentList() {
            return getWorkbenchMenus(this.$router).notice
        },
        fromWorkbench() {
            return isWorkbenchReturn(this.$store.getters.id)
        }
    },
    mounted() {
        if (this.parentList) {
            this.getDictList()
            this.getNotice()
        }
    },
    methods: {
        sanitizeHtml,
        goBackList() {
            this.$router.push(this.parentList || '/index')
        },
        getDictOne(value, list) {
            let label = ''
            try {
                (list || []).forEach(item => {
                    if (item.dictValue === value) {
                        label = item.dictLabel
                    }
                })
            } catch (e) {
                console.error('字典项翻译异常：' + e)
            }
            return label
        },
        dictValueToTagType(value) {
            if (value === '1') return 'primary'
            if (value === '2') return 'success'
            if (value === '3') return 'info'
            if (value === '4') return 'warning'
            if (value === '5') return 'danger'
            return 'info'
        },
        getDictList() {
            getDicts('sys_notice_type').then(res => {
                this.typeOptions = res.data || []
            }).catch(() => {})
        },
        getNotice() {
            this.loading = true
            this.loadError = ''
            getNotice(this.id).then(res => {
                this.notice = res.data || {}
                this.loading = false
                markWorkbenchChanged('pending')
                this.$nextTick(() => {
                    const container = document.getElementsByClassName('markdown-body')[0]
                    if (!container) return
                    const imgList = Array.from(container.getElementsByTagName('img'))
                    imgList.forEach(img => {
                        const altStyle = img.getAttribute('alt')
                        if (altStyle && altStyle.includes(':')) {
                            img.setAttribute('style', altStyle)
                        }
                    })
                })
            }).catch(() => {
                this.loading = false
                this.loadError = '公告详情加载失败，请重试或返回列表'
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.notice-detail-page {
    padding: 20px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.notice-shell {
    max-width: 820px;
    margin: 0 auto;
    padding: 24px 28px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-sm);
}

.notice-toolbar {
    margin-bottom: 16px;
}

.notice-title {
    margin: 0 0 12px;
    font-size: 24px;
    font-weight: 700;
    line-height: 1.35;
    color: var(--pnkx-text);
}

.notice-meta {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    padding-bottom: 16px;
    margin-bottom: 20px;
    border-bottom: 1px solid var(--pnkx-border);
    font-size: 13px;
    color: var(--pnkx-text-secondary);

    &__dot {
        color: var(--pnkx-text-muted);
    }

    .is-mono {
        font-variant-numeric: tabular-nums;
    }
}

.notice-content {
    color: var(--pnkx-text);
    line-height: 1.75;
    font-size: 15px;
    background: transparent !important;

    :deep(pre),
    :deep(code) {
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        border-radius: 6px;
    }

    :deep(pre) {
        padding: 14px 16px;
        border: 1px solid var(--pnkx-border);
        overflow-x: auto;
    }

    :deep(blockquote) {
        margin: 12px 0;
        padding: 10px 14px;
        border-left: 3px solid var(--pnkx-primary);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);
    }
}

.notice-comments {
    margin-top: 24px;
    padding-top: 16px;
    border-top: 1px solid var(--pnkx-border);
}

@media (max-width: 991px) {
    .notice-detail-page {
        padding: 14px;
    }

    .notice-shell {
        padding: 18px 16px;
    }
}
</style>

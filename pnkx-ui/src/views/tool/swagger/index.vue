<template>
    <div class="app-container pnkx-embed-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <div class="pnkx-embed-head-title">
                    <h1 class="pnkx-page-head__title">系统接口（Swagger）</h1>
                    <span class="pnkx-badge">外部嵌入 · 保留原内核</span>
                </div>
                <p class="pnkx-page-head__desc">
                    在线查看 OpenAPI 接口文档；若因跨域或服务未启动无法站内加载，可直接在新窗口打开
                </p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Refresh" size="small" @click="reloadFrame">重新连接</el-button>
                <el-button type="primary" icon="TopRight" size="small" @click="openNewWindow">新窗口打开</el-button>
            </div>
        </header>

        <section class="pnkx-embed-shell" :style="{ height: shellHeight }">
            <div v-if="loading && !failed" class="pnkx-embed-overlay" role="status" aria-live="polite">
                <div class="pnkx-embed-card">
                    <el-icon class="is-loading pnkx-embed-card__spinner" :size="26"><Loading /></el-icon>
                    <h2 class="pnkx-embed-card__title">正在连接 Swagger 接口文档…</h2>
                    <p class="pnkx-embed-card__desc">保留原始 Swagger 内核渲染，加载完成后将自动展示</p>
                    <div class="pnkx-embed-card__actions">
                        <el-button size="small" plain @click="openNewWindow">直接在新窗口打开</el-button>
                    </div>
                </div>
            </div>

            <div v-if="failed" class="pnkx-embed-overlay" role="alert">
                <div class="pnkx-embed-card pnkx-embed-card--error">
                    <h2 class="pnkx-embed-card__title">Swagger 接口文档不可达或拒绝站内嵌入</h2>
                    <p class="pnkx-embed-card__desc">
                        请确认后端接口文档服务已开启且未被策略拦截，可重试连接或直接在新窗口打开原地址。
                    </p>
                    <code class="pnkx-embed-card__url">{{ src }}</code>
                    <div class="pnkx-embed-card__actions">
                        <el-button type="primary" size="small" @click="openNewWindow">新窗口打开</el-button>
                        <el-button size="small" @click="reloadFrame">重新连接</el-button>
                    </div>
                </div>
            </div>

            <iframe
                :key="frameKey"
                :src="src"
                title="系统接口（Swagger）"
                frameborder="no"
                class="pnkx-embed-iframe"
                scrolling="auto"
                @load="handleLoad"
                @error="handleError"
            />
        </section>
    </div>
</template>

<script>
const EMBED_TIMEOUT_MS = 9000

export default {
    name: 'Swagger',
    data() {
        return {
            src: (import.meta.env.VUE_APP_BASE_API || '') + '/swagger-ui.html',
            shellHeight: this.computeHeight(),
            loading: true,
            failed: false,
            frameKey: 0,
            timeoutTimer: null
        }
    },
    mounted() {
        this.startTimeout()
        window.addEventListener('resize', this.handleResize)
    },
    beforeUnmount() {
        this.clearTimer()
        window.removeEventListener('resize', this.handleResize)
    },
    methods: {
        computeHeight() {
            const h = Math.max(520, document.documentElement.clientHeight - 196)
            return `${h}px`
        },
        handleResize() {
            this.shellHeight = this.computeHeight()
        },
        clearTimer() {
            if (this.timeoutTimer) {
                clearTimeout(this.timeoutTimer)
                this.timeoutTimer = null
            }
        },
        startTimeout() {
            this.clearTimer()
            this.timeoutTimer = setTimeout(() => {
                if (this.loading) {
                    this.loading = false
                    this.failed = true
                }
            }, EMBED_TIMEOUT_MS)
        },
        handleLoad() {
            this.clearTimer()
            this.loading = false
            this.failed = false
        },
        handleError() {
            this.clearTimer()
            this.loading = false
            this.failed = true
        },
        reloadFrame() {
            this.failed = false
            this.loading = true
            this.frameKey += 1
            this.startTimeout()
        },
        openNewWindow() {
            window.open(this.src, '_blank', 'noopener,noreferrer')
        }
    }
}
</script>

<style lang="scss" scoped>
.pnkx-embed-page {
    padding: 20px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.pnkx-embed-head-title {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
}

.pnkx-embed-shell {
    position: relative;
    width: 100%;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    overflow: hidden;
    box-shadow: var(--pnkx-shadow-sm);
}

.pnkx-embed-iframe {
    width: 100%;
    height: 100%;
    border: none;
    display: block;
    background: var(--pnkx-surface);
}

.pnkx-embed-overlay {
    position: absolute;
    inset: 0;
    z-index: 2;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 24px;
    background: var(--pnkx-bg);
}

.pnkx-embed-card {
    width: 100%;
    max-width: 480px;
    padding: 28px 24px;
    text-align: center;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-md);

    &--error {
        border-color: var(--pnkx-danger);
    }

    &__spinner {
        color: var(--pnkx-primary);
        margin-bottom: 12px;
    }

    &__title {
        margin: 0 0 8px;
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__desc {
        margin: 0 0 14px;
        font-size: 13px;
        line-height: 1.6;
        color: var(--pnkx-text-secondary);
    }

    &__url {
        display: block;
        margin: 0 0 16px;
        padding: 8px 12px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 8px;
        word-break: break-all;
    }

    &__actions {
        display: flex;
        justify-content: center;
        flex-wrap: wrap;
        gap: 10px;
    }
}
</style>

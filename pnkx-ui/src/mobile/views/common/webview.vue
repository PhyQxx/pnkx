<template>
    <div class="webview-page">
        <van-nav-bar
            :title="title || '浏览网页'"
            fixed
            placeholder
            safe-area-inset-top
            class="webview-navbar"
        >
            <template #left>
                <button
                    type="button"
                    class="webview-nav-btn"
                    aria-label="返回上一页"
                    @click="goBack"
                >
                    <van-icon name="arrow-left" size="18" />
                </button>
            </template>
            <template #right>
                <button
                    v-if="isValidUrl"
                    type="button"
                    class="webview-nav-btn"
                    aria-label="在新窗口打开"
                    @click="openExternal"
                >
                    <van-icon name="expand-o" size="18" />
                </button>
            </template>
        </van-nav-bar>

        <div class="webview-frame">
            <!-- 空态与非法地址态：不渲染 iframe -->
            <div v-if="!isValidUrl" class="webview-state-wrap" role="status">
                <div class="webview-card">
                    <div class="webview-card__icon webview-card__icon--muted">
                        <van-icon name="warning-o" size="28" />
                    </div>
                    <h2 class="webview-card__title">无法打开该网页</h2>
                    <p class="webview-card__desc">缺少有效网页地址参数</p>
                    <div class="webview-card__actions">
                        <van-button type="primary" round block class="webview-card__btn" @click="goBack">
                            返回上一页
                        </van-button>
                    </div>
                </div>
            </div>

            <!-- 合法地址态：渲染 iframe + 加载态/异常态叠加 -->
            <template v-else>
                <iframe
                    :key="frameKey"
                    :src="url"
                    :title="title || '外部网页'"
                    class="webview-iframe"
                    frameborder="0"
                    referrerpolicy="no-referrer"
                    sandbox="allow-scripts allow-same-origin allow-forms allow-popups"
                    @load="handleLoad"
                    @error="handleError"
                />

                <!-- 加载态 -->
                <div v-if="status === 'loading'" class="webview-overlay" role="status" aria-live="polite">
                    <div class="webview-card">
                        <van-loading size="28px" color="var(--pnkx-primary)" class="webview-card__spinner" />
                        <p class="webview-card__title">正在打开外部网页…</p>
                        <p class="webview-card__desc">如目标页面加载缓慢或限制站内嵌入，可直接在新窗口打开</p>
                        <div class="webview-card__actions">
                            <van-button plain round block class="webview-card__btn" @click="openExternal">
                                直接在新窗口打开
                            </van-button>
                        </div>
                    </div>
                </div>

                <!-- 加载失败与拒绝嵌入兜底态 -->
                <div v-else-if="status === 'error'" class="webview-overlay" role="alert">
                    <div class="webview-card webview-card--error">
                        <div class="webview-card__icon webview-card__icon--danger">
                            <van-icon name="close" size="26" />
                        </div>
                        <h2 class="webview-card__title">页面加载失败或不支持站内打开</h2>
                        <p class="webview-card__desc">可重试加载，或在浏览器新窗口打开</p>
                        <div class="webview-card__actions">
                            <van-button type="primary" round block class="webview-card__btn" @click="openExternal">
                                新窗口打开
                            </van-button>
                            <van-button plain round block class="webview-card__btn" @click="reloadFrame">
                                重新加载
                            </van-button>
                        </div>
                    </div>
                </div>
            </template>
        </div>
    </div>
</template>

<script>
const DEFAULT_TIMEOUT_MS = 9000

export default {
    name: 'MWebview',
    data() {
        return {
            status: 'loading', // 'loading' | 'loaded' | 'error'
            frameKey: 0,
            timeoutTimer: null
        }
    },
    computed: {
        title() {
            return String(this.$route.query.title || '').trim()
        },
        url() {
            return String(this.$route.query.url || '').trim()
        },
        isValidUrl() {
            if (!this.url) return false
            return /^https?:\/\/.+/i.test(this.url)
        },
        timeoutMs() {
            const raw = Number(this.$route.query.timeout)
            if (Number.isFinite(raw) && raw >= 500 && raw <= 30000) return raw
            return DEFAULT_TIMEOUT_MS
        }
    },
    watch: {
        url: {
            immediate: true,
            handler() {
                this.initFrameState()
            }
        }
    },
    beforeUnmount() {
        this.clearTimer()
    },
    methods: {
        clearTimer() {
            if (this.timeoutTimer) {
                clearTimeout(this.timeoutTimer)
                this.timeoutTimer = null
            }
        },
        initFrameState() {
            this.clearTimer()
            if (!this.isValidUrl) {
                this.status = 'invalid'
                return
            }
            this.status = 'loading'
            this.timeoutTimer = setTimeout(() => {
                if (this.status === 'loading') {
                    this.status = 'error'
                }
            }, this.timeoutMs)
        },
        handleLoad() {
            this.clearTimer()
            this.status = 'loaded'
        },
        handleError() {
            this.clearTimer()
            this.status = 'error'
        },
        reloadFrame() {
            this.frameKey += 1
            this.initFrameState()
        },
        openExternal() {
            if (!this.isValidUrl) return
            window.open(this.url, '_blank', 'noopener,noreferrer')
        },
        goBack() {
            if (window.history.length > 1) {
                this.$router.back()
            } else {
                this.$router.replace('/m/home')
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.webview-page {
    display: flex;
    flex-direction: column;
    height: 100vh;
    background: var(--pnkx-bg);
    color: var(--pnkx-text);
}

.webview-navbar {
    :deep(.van-nav-bar__left),
    :deep(.van-nav-bar__right) {
        padding: 0 4px;
    }
}

.webview-nav-btn {
    min-width: 44px;
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    border: none;
    background: transparent;
    color: var(--pnkx-text);
    border-radius: 10px;
    cursor: pointer;

    &:active {
        background: var(--pnkx-surface-muted);
    }
}

.webview-frame {
    position: relative;
    flex: 1;
    min-height: 0;
    background: var(--pnkx-bg);
}

.webview-iframe {
    width: 100%;
    height: 100%;
    border: none;
    display: block;
    background: var(--pnkx-surface);
}

.webview-state-wrap,
.webview-overlay {
    position: absolute;
    inset: 0;
    z-index: 2;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 20px 16px;
    background: var(--pnkx-bg);
}

.webview-card {
    width: 100%;
    max-width: 480px;
    padding: 24px 20px;
    text-align: center;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-sm);

    &--error {
        border-color: var(--pnkx-danger);
    }

    &__spinner {
        margin: 0 auto 14px;
        justify-content: center;
    }

    &__icon {
        width: 52px;
        height: 52px;
        margin: 0 auto 12px;
        border-radius: 50%;
        display: flex;
        align-items: center;
        justify-content: center;

        &--muted {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-text-secondary);
        }

        &--danger {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }
    }

    &__title {
        margin: 0 0 8px;
        font-size: 16px;
        font-weight: 600;
        line-height: 1.4;
        color: var(--pnkx-text);
    }

    &__desc {
        margin: 0 0 18px;
        font-size: 13px;
        line-height: 1.6;
        color: var(--pnkx-text-secondary);
    }

    &__actions {
        display: flex;
        flex-direction: column;
        gap: 10px;
    }

    &__btn {
        min-height: 44px;
    }
}
</style>

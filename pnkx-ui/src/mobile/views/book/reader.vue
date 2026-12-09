<template>
    <div class="m-book-reader" :class="{ 'm-book-reader--wide': true }">
        <!-- 顶部：返回 + 章节名（沉浸式自绘栏） -->
        <div class="reader-topbar">
            <button type="button" class="reader-topbar__back" aria-label="返回" @click="goBack">
                <van-icon name="arrow-left" size="18" />
            </button>
            <span class="reader-topbar__title">{{ chapter.chapterName || '章节阅读' }}</span>
            <span class="reader-topbar__back reader-topbar__back--placeholder" aria-hidden="true"></span>
        </div>

        <!-- 加载中 -->
        <div v-if="loading" class="reader-loading">
            <van-loading size="28" color="var(--pnkx-primary)" />
            <span class="reader-loading__text">正在加载章节...</span>
        </div>

        <!-- 错误态 -->
        <div v-else-if="loadError" class="reader-error">
            <van-icon name="warning-o" size="36" color="var(--pnkx-danger)" />
            <div class="reader-error__text">{{ loadError }}</div>
            <div class="reader-error__actions">
                <van-button type="primary" size="small" round @click="loadChapter">重试本章</van-button>
                <van-button plain size="small" round @click="goBack">返回目录</van-button>
            </div>
        </div>

        <template v-else>
            <!-- 正文 -->
            <div ref="scrollEl" class="reader-scroll">
                <div class="reader-paper">
                    <div class="reader-inner" :style="{ fontSize: fontSizes[fontIndex] + 'px', lineHeight: '1.9' }">
                        <div class="reader-inner__title">{{ chapter.chapterName || '未命名章节' }}</div>
                        <div class="reader-inner__meta">
                            <span>第 {{ chapter.chapterNo || '-' }} 章</span>
                            <span v-if="chapter.wordCount"> · {{ formatWordCount(chapter.wordCount) }}</span>
                        </div>
                        <div v-if="chapter.content" class="reader-inner__content">{{ chapter.content }}</div>
                        <div v-else class="reader-empty">
                            <p>本章暂无正文内容</p>
                            <van-button size="small" plain round @click="openCatalog">返回目录</van-button>
                        </div>

                        <div class="reader-end">
                            <div class="reader-end__nav">
                                <button
                                    type="button"
                                    class="reader-end__btn"
                                    :disabled="!previous"
                                    @click="goPrevious"
                                >
                                    <van-icon name="arrow-left" size="14" />
                                    上一章
                                </button>
                                <button type="button" class="reader-end__btn" @click="openCatalog">
                                    <van-icon name="bars" size="14" />
                                    目录
                                </button>
                                <button
                                    type="button"
                                    class="reader-end__btn"
                                    :disabled="!next"
                                    @click="goNext"
                                >
                                    下一章
                                    <van-icon name="arrow" size="14" />
                                </button>
                            </div>
                            <span v-if="!next" class="reader-end__tip">— 全书完 —</span>
                        </div>
                    </div>
                </div>
            </div>

            <!-- 底部工具栏 -->
            <div class="reader-toolbar">
                <button type="button" class="reader-toolbar__btn" :disabled="!previous" aria-label="上一章" @click="goPrevious">
                    <van-icon name="arrow-left" size="20" />
                </button>
                <button type="button" class="reader-toolbar__btn" aria-label="目录" @click="openCatalog">
                    <van-icon name="bars" size="20" />
                </button>
                <button type="button" class="reader-toolbar__btn" aria-label="阅读设置" @click="toggleSetting">
                    <van-icon name="setting-o" size="20" />
                </button>
                <button type="button" class="reader-toolbar__btn" :disabled="!next" aria-label="下一章" @click="goNext">
                    <van-icon name="arrow" size="20" />
                </button>
            </div>

            <!-- 设置面板 -->
            <div v-if="showSetting" class="reader-setting">
                <div class="reader-setting__group">
                    <span class="reader-setting__label">字号</span>
                    <div class="reader-setting__controls">
                        <button
                            type="button"
                            class="reader-setting__size"
                            :class="{ active: fontIndex > 0 }"
                            :disabled="fontIndex <= 0"
                            aria-label="减小字号"
                            @click="changeFont(-1)"
                        >
                            <van-icon name="minus" size="14" />
                        </button>
                        <span class="reader-setting__current">{{ fontSizes[fontIndex] }}</span>
                        <button
                            type="button"
                            class="reader-setting__size"
                            :class="{ active: fontIndex < fontSizes.length - 1 }"
                            :disabled="fontIndex >= fontSizes.length - 1"
                            aria-label="增大字号"
                            @click="changeFont(1)"
                        >
                            <van-icon name="plus" size="14" />
                        </button>
                    </div>
                </div>
                <div class="reader-setting__group">
                    <span class="reader-setting__label">护眼底色</span>
                    <div class="reader-setting__controls">
                        <button
                            type="button"
                            class="reader-setting__mode"
                            :class="{ active: !isDarkTheme }"
                            @click="setGlobalTheme('light')"
                        >
                            亮色暖纸
                        </button>
                        <button
                            type="button"
                            class="reader-setting__mode"
                            :class="{ active: isDarkTheme }"
                            @click="setGlobalTheme('dark')"
                        >
                            暗夜深蓝灰
                        </button>
                    </div>
                </div>
            </div>
        </template>
    </div>
</template>

<script>
import { getReaderData, updateReadingProgress } from '@/api/px/app/book'
import { showToast } from '@/mobile/utils/ui'

const SETTING_KEY = 'book_reader_setting'

export default {
    name: 'MBookReader',
    data() {
        return {
            chapterId: null,
            chapter: {},
            previous: null,
            next: null,
            loading: true,
            loadError: '',
            showSetting: false,
            fontIndex: 1,
            fontSizes: [15, 17, 19, 21]
        }
    },
    computed: {
        isDarkTheme() {
            return this.$store?.getters?.theme === 'dark'
                || (typeof document !== 'undefined' && document.documentElement.getAttribute('data-theme') === 'dark')
        }
    },
    watch: {
        fontIndex() {
            this.saveSetting()
        }
    },
    mounted() {
        this.chapterId = this.$route.query.chapterId
        this.restoreSetting()
        window.addEventListener('keydown', this.handleKeydown)
        if (!this.chapterId || this.chapterId === 'undefined') {
            showToast('参数错误')
            setTimeout(() => this.goBack(), 800)
            return
        }
        this.loadChapter()
    },
    beforeUnmount() {
        window.removeEventListener('keydown', this.handleKeydown)
        this.saveSetting()
    },
    methods: {
        async loadChapter() {
            if (!this.chapterId) return
            this.loading = true
            this.loadError = ''
            try {
                const res = await getReaderData(this.chapterId)
                if (res.code === 200 && res.data) {
                    this.chapter = res.data.chapter || {}
                    this.previous = res.data.previous || null
                    this.next = res.data.next || null
                    this.saveProgressQuiet()
                } else {
                    this.loadError = '章节数据为空，请重试'
                }
            } catch (e) {
                console.error('加载章节失败:', e)
                this.loadError = '章节加载失败，请检查网络后重试'
                showToast('加载失败')
            } finally {
                this.loading = false
                this.$nextTick(() => {
                    if (this.$refs.scrollEl) this.$refs.scrollEl.scrollTop = 0
                })
            }
        },

        saveProgressQuiet() {
            updateReadingProgress(this.chapterId).catch(() => {})
        },

        goPrevious() {
            if (!this.previous) return
            this.chapterId = this.previous.id
            this.loadChapter()
        },

        goNext() {
            if (!this.next) return
            this.chapterId = this.next.id
            this.loadChapter()
        },

        handleKeydown(event) {
            if (event.key === 'ArrowLeft') this.goPrevious()
            if (event.key === 'ArrowRight') this.goNext()
        },

        openCatalog() {
            this.goBack()
        },

        goBack() {
            if (window.history.state && window.history.state.back) {
                this.$router.back()
            } else {
                this.$router.replace('/m/book')
            }
        },

        toggleSetting() {
            this.showSetting = !this.showSetting
        },

        changeFont(delta) {
            const next = this.fontIndex + delta
            if (next >= 0 && next < this.fontSizes.length) {
                this.fontIndex = next
            }
        },

        setGlobalTheme(mode) {
            if (this.$store && typeof this.$store.commit === 'function') {
                this.$store.commit('app/SET_THEME', mode)
            } else {
                if (typeof document !== 'undefined') {
                    document.documentElement.setAttribute('data-theme', mode)
                }
                try {
                    localStorage.setItem('App-Theme', mode)
                } catch (e) { /* ignore */ }
            }
        },

        formatWordCount(n) {
            if (!n) return ''
            if (n >= 10000) return (n / 10000).toFixed(1) + '万字'
            return n + '字'
        },

        saveSetting() {
            try {
                localStorage.setItem(SETTING_KEY, JSON.stringify({
                    fontIndex: this.fontIndex
                }))
            } catch (e) { /* ignore */ }
        },

        restoreSetting() {
            try {
                const raw = localStorage.getItem(SETTING_KEY)
                if (raw) {
                    const s = JSON.parse(raw)
                    if (s && typeof s.fontIndex === 'number' && s.fontIndex >= 0 && s.fontIndex < this.fontSizes.length) {
                        this.fontIndex = s.fontIndex
                    }
                }
            } catch (e) { /* ignore */ }
        }
    }
}
</script>

<style lang="scss" scoped>
/*
 * 移动端章节阅读器（Decision 3）：
 * 全量接入方向 C 护眼阅读令牌：
 * - 亮色模式：柔和暖纸底（--pnkx-reader-bg / --pnkx-reader-surface / --pnkx-reader-text）
 * - 暗色模式：低眩光深蓝灰护眼底（--pnkx-reader-bg / --pnkx-reader-surface / --pnkx-reader-text）
 */
.m-book-reader {
    height: 100vh;
    height: 100dvh;
    display: flex;
    flex-direction: column;
    position: relative;
    background-color: var(--pnkx-reader-bg);
    color: var(--pnkx-reader-text);
    transition: background-color 0.25s ease, color 0.25s ease;
}

.reader-topbar {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    padding: calc(4px + env(safe-area-inset-top)) 8px 4px;
    background: var(--pnkx-reader-surface);
    border-bottom: 1px solid var(--pnkx-reader-border);

    &__back {
        width: 44px;
        height: 44px;
        border: none;
        background: transparent;
        color: var(--pnkx-reader-text);
        display: flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;

        &:active {
            opacity: 0.65;
        }

        &--placeholder {
            pointer-events: none;
        }
    }

    &__title {
        flex: 1;
        min-width: 0;
        text-align: center;
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-reader-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
}

.reader-loading,
.reader-error {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 14px;
    padding: 24px;
    text-align: center;

    &__text {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
    }

    &__actions {
        display: flex;
        gap: 12px;
    }
}

.reader-scroll {
    flex: 1;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
    padding: 12px 12px 120px;
}

.reader-paper {
    max-width: 680px;
    margin: 0 auto;
    background: var(--pnkx-reader-surface);
    border: 1px solid var(--pnkx-reader-border);
    border-radius: 12px;
    box-shadow: var(--pnkx-shadow-1);
}

.reader-inner {
    padding: 22px 18px 28px;
    color: var(--pnkx-reader-text);

    &__title {
        font-size: 20px;
        font-weight: 700;
        color: var(--pnkx-reader-text);
        text-align: center;
        margin-bottom: 6px;
        line-height: 1.35;
    }

    &__meta {
        text-align: center;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;
        margin-bottom: 20px;
    }

    &__content {
        font-size: inherit;
        white-space: pre-wrap;
        word-break: break-word;
        color: var(--pnkx-reader-text);
    }
}

.reader-empty {
    padding: 36px 0;
    text-align: center;
    color: var(--pnkx-text-secondary);
    font-size: 14px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
}

.reader-end {
    margin-top: 28px;
    text-align: center;

    &__nav {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        padding-top: 14px;
        border-top: 1px solid var(--pnkx-reader-border);
    }

    &__btn {
        min-height: 44px;
        padding: 0 12px;
        border: 1px solid var(--pnkx-reader-border);
        border-radius: 8px;
        background: var(--pnkx-reader-bg);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        gap: 4px;
        font-size: 13px;
        color: var(--pnkx-primary);
        cursor: pointer;

        &:disabled {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-text-muted);
            border-color: var(--pnkx-border);
            cursor: not-allowed;
        }

        &:active:not(:disabled) {
            opacity: 0.72;
        }
    }

    &__tip {
        display: block;
        margin-top: 12px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }
}

.reader-toolbar {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: 10;
    display: flex;
    align-items: center;
    justify-content: space-around;
    padding: 4px 0 calc(4px + env(safe-area-inset-bottom));
    background-color: var(--pnkx-reader-surface);
    border-top: 1px solid var(--pnkx-reader-border);

    &__btn {
        flex: 1;
        min-height: 44px;
        border: none;
        background: transparent;
        display: flex;
        align-items: center;
        justify-content: center;
        color: var(--pnkx-reader-text);
        cursor: pointer;

        &:disabled {
            color: var(--pnkx-text-muted);
            opacity: 0.48;
            cursor: not-allowed;
        }

        &:active:not(:disabled) {
            opacity: 0.65;
        }
    }
}

.reader-setting {
    position: fixed;
    left: 0;
    right: 0;
    bottom: calc(52px + env(safe-area-inset-bottom));
    z-index: 9;
    background-color: var(--pnkx-reader-surface);
    border-top: 1px solid var(--pnkx-reader-border);
    padding: 14px 16px;
    box-shadow: var(--pnkx-shadow-2);
    display: flex;
    flex-direction: column;
    gap: 14px;

    &__group {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
    }

    &__label {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
        font-weight: 500;
    }

    &__controls {
        display: flex;
        align-items: center;
        gap: 10px;
    }

    &__size {
        min-width: 44px;
        height: 36px;
        border-radius: 18px;
        border: 1px solid var(--pnkx-reader-border);
        background-color: var(--pnkx-reader-bg);
        color: var(--pnkx-reader-text);
        display: flex;
        align-items: center;
        justify-content: center;
        cursor: pointer;

        &.active {
            border-color: var(--pnkx-primary);
            background-color: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }

        &:disabled {
            background-color: var(--pnkx-surface-muted);
            color: var(--pnkx-text-muted);
            border-color: var(--pnkx-border);
            cursor: not-allowed;
        }
    }

    &__current {
        font-size: 14px;
        font-weight: 700;
        color: var(--pnkx-reader-text);
        min-width: 28px;
        text-align: center;
        font-variant-numeric: tabular-nums;
    }

    &__mode {
        min-height: 36px;
        padding: 0 12px;
        border-radius: 999px;
        border: 1px solid var(--pnkx-reader-border);
        background: var(--pnkx-reader-bg);
        color: var(--pnkx-reader-text);
        font-size: 12px;
        font-weight: 500;
        cursor: pointer;

        &.active {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }
    }
}

@media (min-width: 600px) {
    .reader-scroll {
        padding: 20px 24px 128px;
    }

    .reader-inner {
        padding: 36px 40px 32px;
    }

    .reader-toolbar,
    .reader-setting {
        left: 50%;
        right: auto;
        transform: translateX(-50%);
        width: 100%;
        max-width: 680px;
        border-left: 1px solid var(--pnkx-reader-border);
        border-right: 1px solid var(--pnkx-reader-border);
    }
}
</style>

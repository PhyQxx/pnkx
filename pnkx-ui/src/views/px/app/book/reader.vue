<template>
    <div class="reader-page">
        <header class="reader-header">
            <el-button link :icon="Back" class="reader-back-btn" @click="backToChapters">返回章节列表</el-button>
            <span class="book-name">《{{ chapter.bookTitle || '章节阅读' }}》</span>
            <div class="quick-actions">
                <el-button :disabled="loading || !previous" :icon="ArrowLeft" @click="turnPage(previous)">上一页</el-button>
                <el-button type="primary" :disabled="loading || !next" @click="turnPage(next)">
                    下一页<el-icon class="el-icon--right"><ArrowRight /></el-icon>
                </el-button>
            </div>
        </header>

        <main class="reader-paper" aria-live="polite">
            <div v-if="loading" class="reader-skeleton">
                <el-skeleton :rows="10" animated />
            </div>

            <div v-else-if="loadError" class="reader-state reader-state--error">
                <el-alert :title="loadError" :type="loadForbidden ? 'warning' : 'error'" :closable="false" show-icon />
                <div class="reader-state__actions">
                    <el-button v-if="!loadForbidden" type="primary" @click="loadChapter(currentChapterId)">重试本章</el-button>
                    <el-button @click="backToChapters">返回章节列表</el-button>
                </div>
            </div>

            <template v-else>
                <h1>{{ chapter.chapterName || '未命名章节' }}</h1>
                <p class="chapter-meta">
                    第 {{ chapter.chapterNo || '-' }} 章
                    <span v-if="chapter.wordCount"> · {{ chapter.wordCount }} 字</span>
                </p>

                <article v-if="chapter.content" class="chapter-content">{{ chapter.content }}</article>
                <div v-else class="reader-state reader-state--empty">
                    <el-empty description="本章暂无正文内容">
                        <div class="reader-state__actions">
                            <el-button @click="backToChapters">返回章节列表</el-button>
                            <el-button v-if="next" type="primary" @click="turnPage(next)">阅读下一章</el-button>
                        </div>
                    </el-empty>
                </div>

                <nav class="bottom-nav" aria-label="章节翻页">
                    <button type="button" :disabled="!previous" @click="turnPage(previous)">
                        <small>上一页</small>
                        <span>{{ previous?.chapterName || '已经是第一页' }}</span>
                    </button>
                    <button type="button" class="next" :disabled="!next" @click="turnPage(next)">
                        <small>下一页</small>
                        <span>{{ next?.chapterName || '已经是最后一页' }}</span>
                    </button>
                </nav>
            </template>
        </main>
    </div>
</template>

<script setup>
import { getCurrentInstance, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ArrowLeft, ArrowRight, Back } from '@element-plus/icons-vue'
import { getReaderData, updateReadingProgress } from '@/api/px/app/book'
import { isForbidden } from '@/utils/request'

const { proxy } = getCurrentInstance()
const loading = ref(false)
const loadError = ref('')
const loadForbidden = ref(false)
const currentChapterId = ref(null)
const chapter = reactive({})
const previous = ref(null)
const next = ref(null)
let requestSeq = 0

function loadChapter(id) {
    if (!id) return
    const seq = ++requestSeq
    currentChapterId.value = id
    loading.value = true
    loadError.value = ''
    loadForbidden.value = false
    getReaderData(id).then(res => {
        if (seq !== requestSeq) return
        const data = res.data || {}
        Object.keys(chapter).forEach(key => delete chapter[key])
        Object.assign(chapter, data.chapter || {})
        previous.value = data.previous || null
        next.value = data.next || null
        if (chapter.id) updateReadingProgress(chapter.id).catch(() => {})
        window.scrollTo({ top: 0, behavior: 'smooth' })
    }).catch(err => {
        if (seq !== requestSeq) return
        loadForbidden.value = isForbidden(err)
        loadError.value = loadForbidden.value
            ? '当前账号无权阅读该章节，请联系书籍所有者或返回书城。'
            : '章节内容读取失败，请稍后重试。'
    }).finally(() => {
        if (seq === requestSeq) loading.value = false
    })
}

function turnPage(target) {
    if (!target?.id) return
    proxy.$router.push({ name: 'MyBookReader', params: { chapterId: target.id } })
}

function backToChapters() {
    if (chapter.bookId) {
        proxy.$router.push({ name: 'MyBookChapter', query: { bookId: chapter.bookId } })
    } else {
        proxy.$router.push('/myapp/book')
    }
}

function handleKeydown(event) {
    if (['INPUT', 'TEXTAREA'].includes(document.activeElement?.tagName)) return
    if (event.key === 'ArrowLeft') turnPage(previous.value)
    if (event.key === 'ArrowRight') turnPage(next.value)
}

watch(() => proxy.$route.params.chapterId, id => loadChapter(id), { immediate: true })
onMounted(() => window.addEventListener('keydown', handleKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', handleKeydown))
</script>

<style lang="scss" scoped>
.reader-page {
    min-height: calc(100vh - 84px);
    background: var(--pnkx-reader-bg);
    color: var(--pnkx-reader-text);
    padding: 20px;
    transition: background-color var(--duration-normal) var(--ease-default),
        color var(--duration-normal) var(--ease-default);
}

.reader-header {
    position: sticky;
    top: 0;
    z-index: 3;
    max-width: 960px;
    margin: 0 auto 18px;
    padding: 10px 16px;
    background: var(--pnkx-reader-surface);
    border: 1px solid var(--pnkx-reader-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-1);
    display: grid;
    grid-template-columns: 1fr auto 1fr;
    align-items: center;
    gap: 12px;

    .reader-back-btn {
        justify-self: start;
        color: var(--pnkx-reader-text);

        &:hover {
            color: var(--pnkx-primary);
        }
    }

    .book-name {
        color: var(--pnkx-text-secondary);
        font-size: 14px;
        font-weight: 500;
        text-align: center;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    .quick-actions {
        display: flex;
        justify-content: flex-end;
        gap: 8px;

        :deep(.el-button + .el-button) {
            margin-left: 0;
        }
    }
}

.reader-paper {
    max-width: 880px;
    min-height: 70vh;
    margin: 0 auto;
    padding: 52px 68px;
    background: var(--pnkx-reader-surface);
    border: 1px solid var(--pnkx-reader-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-2);

    h1 {
        margin: 0;
        text-align: center;
        color: var(--pnkx-reader-text);
        font-size: 28px;
        font-weight: 700;
        line-height: 1.35;
    }

    .chapter-meta {
        text-align: center;
        color: var(--pnkx-text-secondary);
        font-size: 13px;
        font-variant-numeric: tabular-nums;
        margin: 12px 0 40px;
    }

    .chapter-content {
        white-space: pre-wrap;
        word-break: break-word;
        color: var(--pnkx-reader-text);
        font-size: 18px;
        line-height: 2;
        letter-spacing: 0.01em;
    }
}

.reader-skeleton {
    padding: 20px 0;
}

.reader-state {
    padding: 36px 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 18px;

    &--error {
        align-items: stretch;
        max-width: 560px;
        margin: 0 auto;
    }

    &__actions {
        display: flex;
        justify-content: center;
        gap: 12px;
    }
}

.bottom-nav {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 16px;
    margin-top: 56px;
    padding-top: 24px;
    border-top: 1px solid var(--pnkx-reader-border);

    button {
        border: 1px solid var(--pnkx-reader-border);
        background: var(--pnkx-reader-bg);
        border-radius: var(--pnkx-radius-md);
        padding: 14px 16px;
        text-align: left;
        cursor: pointer;
        color: var(--pnkx-reader-text);
        transition: border-color var(--duration-fast) var(--ease-default),
            background-color var(--duration-fast) var(--ease-default);

        &:hover:not(:disabled) {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-surface-muted);
        }

        &.next {
            text-align: right;
        }

        &:disabled {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-text-muted);
            border-color: var(--pnkx-border);
            cursor: not-allowed;
        }
    }

    small,
    span {
        display: block;
    }

    small {
        color: var(--pnkx-text-secondary);
        font-size: 12px;
        margin-bottom: 5px;
    }

    span {
        font-size: 14px;
        font-weight: 500;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
}

@media (max-width: 991.98px) {
    .reader-page {
        padding: 12px;
    }

    .reader-header {
        grid-template-columns: auto 1fr;
        padding: 10px 12px;

        .book-name {
            display: none;
        }
    }

    .reader-paper {
        padding: 32px 24px;

        h1 {
            font-size: 22px;
        }

        .chapter-content {
            font-size: 17px;
            line-height: 1.9;
        }
    }

    .bottom-nav {
        grid-template-columns: 1fr;
        gap: 12px;

        button.next {
            text-align: left;
        }
    }
}
</style>

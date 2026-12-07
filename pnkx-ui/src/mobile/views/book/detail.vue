<template>
    <div class="m-book-detail">
        <!-- 头部信息卡 -->
        <div class="book-hero" :class="'hero-' + coverScheme">
            <div class="book-hero__row">
                <div class="book-hero__cover">
                    <van-icon name="bookmark" size="40" class="book-hero__cover-icon" />
                    <span class="book-hero__spine"></span>
                </div>
                <div class="book-hero__meta">
                    <div class="book-hero__title">{{ book.title }}</div>
                    <div class="book-hero__author">{{ book.author || '未知作者' }}</div>
                    <div class="book-hero__tags">
                        <span class="book-hero__tag">{{ statusLabel }}</span>
                        <span class="book-hero__tag">{{ book.chapterCount || 0 }} 章</span>
                    </div>
                </div>
                <button class="book-hero__edit" @click="handleEdit">
                    <van-icon name="edit" size="16" />
                </button>
            </div>
            <div v-if="book.description" class="book-hero__desc">{{ book.description }}</div>
        </div>

        <!-- 继续阅读按钮 -->
        <div class="m-page" style="padding-bottom: 0">
            <div class="book-continue" @click="handleContinue">
                <van-icon name="eye-o" size="16" />
                <span class="book-continue__text">{{ continueLabel }}</span>
                <van-icon name="arrow" size="14" />
            </div>
        </div>

        <!-- 读书摘录 -->
        <div class="book-excerpts">
            <div class="book-excerpts__header">
                <div class="m-section-title" style="margin: 0">
                    摘录<span class="book-excerpts__count">{{ excerpts.length }}</span>
                </div>
                <button class="book-excerpts__add" @click="openExcerptForm()">
                    <van-icon name="edit" size="13" />
                    记一句
                </button>
            </div>
            <div v-if="excerptLoading" class="book-excerpts__empty">加载中…</div>
            <div v-else-if="excerpts.length === 0" class="book-excerpts__empty">
                <van-icon name="notes-o" size="28" color="var(--pnkx-text-muted)" />
                <span>读到喜欢的句子，随手记在这里</span>
            </div>
            <div v-for="item in excerpts" :key="item.id" class="book-excerpt">
                <div class="book-excerpt__content">{{ item.content }}</div>
                <div v-if="item.note" class="book-excerpt__note">{{ item.note }}</div>
                <div class="book-excerpt__foot">
                    <span v-if="item.chapterRef" class="book-excerpt__ref">{{ item.chapterRef }}</span>
                    <span class="book-excerpt__time">{{ formatTime(item.createTime) }}</span>
                    <span class="book-excerpt__actions">
                        <button class="book-excerpt__btn" @click="openExcerptForm(item)">编辑</button>
                        <button class="book-excerpt__btn book-excerpt__btn--danger" @click="removeExcerpt(item)">删除</button>
                    </span>
                </div>
            </div>
        </div>

        <!-- 章节目录 -->
        <div class="book-catalog">
            <div class="book-catalog__header">
                <div class="m-section-title" style="margin: 0 0 10px">目录</div>
                <van-search
                    v-model="chapterKeyword"
                    placeholder="搜索章节"
                    shape="round"
                    :clearable="true"
                    class="book-catalog__search"
                    @search="searchChapters"
                    @clear="searchChapters"
                />
            </div>

            <van-list
                v-model:loading="chapterLoading"
                :finished="chapterFinished"
                finished-text="没有更多了"
                @load="loadMoreChapters"
            >
                <div v-if="chapterList.length === 0 && !chapterLoading" class="m-empty">
                    <van-icon name="bookmark-o" size="36" color="var(--pnkx-text-muted)" />
                    <span>暂无章节</span>
                </div>
                <div
                    v-for="ch in chapterList"
                    :key="ch.id"
                    class="book-chapter"
                    :class="{ 'book-chapter--current': isCurrentChapter(ch.id) }"
                    @click="handleReadChapter(ch)"
                >
                    <span class="book-chapter__no">第{{ ch.chapterNo }}章</span>
                    <span class="book-chapter__name">{{ ch.chapterName }}</span>
                    <span v-if="ch.wordCount" class="book-chapter__words">{{ formatWordCount(ch.wordCount) }}</span>
                    <van-icon v-if="isCurrentChapter(ch.id)" name="success" size="14" class="book-chapter__check" />
                </div>
            </van-list>
        </div>

        <!-- 新增 / 编辑摘录 -->
        <van-popup :show="excerptOpen" position="bottom" round closeable teleport="body" class="excerpt-form"
                   @update:show="excerptOpen = $event">
            <div class="excerpt-form__title">{{ excerptForm.id ? '编辑摘录' : '记一句摘录' }}</div>
            <van-cell-group :border="false">
                <van-field
                    v-model="excerptForm.content"
                    type="textarea"
                    rows="3"
                    autosize
                    label="摘录"
                    placeholder="摘录原文，最多 2000 字"
                    maxlength="2000"
                    show-word-limit
                />
                <van-field v-model="excerptForm.chapterRef" label="章节 / 页码" placeholder="选填，如：第三章 / P.128" maxlength="100" />
                <van-field v-model="excerptForm.note" label="感想" placeholder="选填" maxlength="500" />
            </van-cell-group>
            <div class="excerpt-form__actions">
                <van-button round type="primary" block :loading="excerptSaving" @click="saveExcerpt">
                    {{ excerptForm.id ? '保存' : '添加摘录' }}
                </van-button>
            </div>
        </van-popup>
    </div>
</template>

<script>
import { addExcerpt, deleteExcerpts, getBook, listChapters, listExcerpts, updateExcerpt } from '@/api/px/app/book'
import { parseTime } from '@/utils/time'
import { showToast, mConfirm } from '@/mobile/utils/ui'

export default {
    name: 'MBookDetail',
    data() {
        return {
            bookId: null,
            book: {},
            chapterKeyword: '',
            chapterList: [],
            chapterLoading: false,
            chapterFetching: false,
            chapterFinished: false,
            chapterPageNum: 1,
            chapterPageSize: 30,
            chapterTotal: 0,
            excerpts: [],
            excerptLoading: false,
            excerptSaving: false,
            excerptOpen: false,
            excerptForm: { id: null, content: '', chapterRef: '', note: '' }
        }
    },
    computed: {
        coverScheme() {
            return String((this.book.id || 0) % 5)
        },
        statusLabel() {
            const map = { reading: '在读', finished: '已读完', shelved: '书架' }
            return map[this.book.status] || '在读'
        },
        continueLabel() {
            if (this.book.lastReadChapterId && this.book.lastReadChapterName) {
                return '继续阅读 · ' + this.book.lastReadChapterName
            }
            return '开始阅读'
        }
    },
    mounted() {
        this.bookId = this.$route.query.id
        // 缺少 id 参数（非法入口），直接返回
        if (!this.bookId || this.bookId === 'undefined') {
            showToast('参数错误')
            setTimeout(() => this.$router.back(), 800)
            return
        }
        this.loadBook()
        this.loadExcerpts()
        // 章节列表由 van-list 自动触发首次 load
    },
    methods: {
        async loadBook() {
            if (!this.bookId || this.bookId === 'undefined') return
            try {
                const res = await getBook(this.bookId)
                if (res.code === 200 && res.data) {
                    this.book = res.data
                }
            } catch (e) {
                console.error('加载书籍失败:', e)
            }
        },

        async loadChapters(refresh = false) {
            if (!this.bookId || this.bookId === 'undefined') {
                this.chapterLoading = false
                return
            }
            if (this.chapterFetching) {
                this.chapterLoading = false
                return
            }
            this.chapterFetching = true
            this.chapterLoading = true
            if (refresh) {
                this.chapterPageNum = 1
                this.chapterList = []
                this.chapterFinished = false
            }
            try {
                const params = {
                    bookId: this.bookId,
                    pageNum: this.chapterPageNum,
                    pageSize: this.chapterPageSize
                }
                if (this.chapterKeyword) params.chapterName = this.chapterKeyword
                const res = await listChapters(params)
                if (res.code === 200) {
                    const list = res.rows || []
                    this.chapterTotal = res.total || 0
                    this.chapterList = refresh ? list : [...this.chapterList, ...list]
                    this.chapterFinished = this.chapterList.length >= this.chapterTotal
                }
            } catch (e) {
                console.error('加载章节失败:', e)
            } finally {
                this.chapterFetching = false
                this.chapterLoading = false
            }
        },

        async loadExcerpts() {
            if (!this.bookId || this.bookId === 'undefined') return
            this.excerptLoading = true
            try {
                const res = await listExcerpts({ bookId: this.bookId })
                if (res.code === 200) this.excerpts = res.data || []
            } catch (e) {
                // 摘录加载失败不打断阅读：显示为空，下次进入重试
                this.excerpts = []
            } finally {
                this.excerptLoading = false
            }
        },

        openExcerptForm(item) {
            this.excerptForm = item
                ? { id: item.id, content: item.content || '', chapterRef: item.chapterRef || '', note: item.note || '' }
                : { id: null, content: '', chapterRef: '', note: '' }
            this.excerptOpen = true
        },

        async saveExcerpt() {
            const content = this.excerptForm.content.trim()
            if (!content) {
                showToast('请填写摘录内容')
                return
            }
            this.excerptSaving = true
            const payload = {
                bookId: this.bookId,
                content,
                chapterRef: this.excerptForm.chapterRef.trim(),
                note: this.excerptForm.note.trim()
            }
            try {
                await (this.excerptForm.id
                    ? updateExcerpt({ id: this.excerptForm.id, ...payload })
                    : addExcerpt(payload))
                this.excerptOpen = false
                showToast(this.excerptForm.id ? '摘录已更新' : '已添加摘录')
                await this.loadExcerpts()
            } catch (e) {
                showToast('保存失败')
            } finally {
                this.excerptSaving = false
            }
        },

        async removeExcerpt(item) {
            try {
                await mConfirm('提示', '确认删除这条摘录吗？')
            } catch (e) {
                return
            }
            try {
                await deleteExcerpts(item.id)
                this.excerpts = this.excerpts.filter(row => row.id !== item.id)
                showToast('已删除')
            } catch (e) {
                showToast('删除失败')
            }
        },

        formatTime(value) {
            return value ? parseTime(value, '{m}-{d} {h}:{i}') : ''
        },

        loadMoreChapters() {
            this.chapterPageNum = Math.floor(this.chapterList.length / this.chapterPageSize) + 1
            this.loadChapters(this.chapterList.length === 0)
        },

        searchChapters() {
            this.loadChapters(true)
        },

        isCurrentChapter(id) {
            return this.book.lastReadChapterId === id
        },

        formatWordCount(n) {
            if (!n) return ''
            if (n >= 10000) return (n / 10000).toFixed(1) + '万字'
            return n + '字'
        },

        goReader(chapterId) {
            const path = `/m/book/reader?chapterId=${chapterId}`
            if (this.$router.resolve(path).matched.length === 0) {
                showToast('功能即将上线')
                return
            }
            this.$router.push(path)
        },

        handleContinue() {
            const id = this.book.lastReadChapterId || this.book.firstChapterId
            if (!id) {
                showToast('暂无可读章节')
                return
            }
            this.goReader(id)
        },

        handleReadChapter(ch) {
            this.goReader(ch.id)
        },

        handleEdit() {
            const path = `/m/book/edit?id=${this.bookId}`
            if (this.$router.resolve(path).matched.length === 0) {
                showToast('功能即将上线')
                return
            }
            this.$router.push(path)
        }
    }
}
</script>

<style lang="scss" scoped>
.m-book-detail {
    min-height: calc(100vh - 46px);
    background: var(--pnkx-bg);
    padding-bottom: 24px;
}

/* 头部信息卡（Direction C 暗色防线：使用高对比表面底 + 左侧色标，禁止暗色亮渐变叠白字） */
.book-hero {
    position: relative;
    margin: 12px 12px 0;
    padding: 16px 14px 14px;
    border-radius: 14px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-left: 4px solid var(--pnkx-primary);
    box-shadow: var(--pnkx-shadow-1);
    overflow: hidden;

    &.hero-0 { border-left-color: var(--pnkx-primary); }
    &.hero-1 { border-left-color: var(--pnkx-danger); }
    &.hero-2 { border-left-color: var(--pnkx-success); }
    &.hero-3 { border-left-color: var(--pnkx-warning); }
    &.hero-4 { border-left-color: var(--pnkx-info); }

    &__row {
        position: relative;
        display: flex;
        align-items: center;
    }

    &__cover {
        position: relative;
        width: 70px;
        height: 95px;
        border-radius: 8px;
        background: var(--pnkx-primary-soft);
        border: 1px solid var(--pnkx-border);
        display: flex;
        align-items: center;
        justify-content: center;
        margin-right: 14px;
        flex-shrink: 0;
        overflow: hidden;
    }

    &__cover-icon {
        color: var(--pnkx-primary);
    }

    &__spine {
        position: absolute;
        left: 0;
        top: 0;
        bottom: 0;
        width: 5px;
        background: var(--pnkx-primary);
        opacity: 0.4;
    }

    &__meta {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
    }

    &__title {
        font-size: 19px;
        font-weight: 700;
        color: var(--pnkx-text);
        line-height: 1.3;
        margin-bottom: 3px;
        word-break: break-word;
    }

    &__author {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
        margin-bottom: 7px;
    }

    &__tags {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
    }

    &__tag {
        font-size: 11px;
        padding: 2px 9px;
        border-radius: 999px;
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        color: var(--pnkx-text-secondary);
    }

    &__edit {
        flex-shrink: 0;
        width: 44px;
        height: 44px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        display: flex;
        align-items: center;
        justify-content: center;

        &:active { opacity: 0.8; }
    }

    &__desc {
        position: relative;
        margin-top: 12px;
        padding: 10px 12px;
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        border-radius: 8px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        line-height: 1.7;
        word-break: break-word;
    }
}

/* 继续阅读 */
.book-continue {
    display: flex;
    align-items: center;
    gap: 6px;
    min-height: 44px;
    border-radius: 10px;
    background: var(--pnkx-primary);
    color: var(--pnkx-text-inverse);
    padding: 0 14px;
    box-shadow: var(--pnkx-shadow-1);

    &__text {
        flex: 1;
        text-align: center;
        font-size: 14px;
        font-weight: 600;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &:active { opacity: 0.85; }
}

/* 摘录 */
.book-excerpts {
    margin-top: 12px;
    background: var(--pnkx-surface);
    border-radius: 12px;
    padding: 14px 12px 4px;

    &__header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        margin-bottom: 6px;
    }

    &__count {
        margin-left: 6px;
        font-size: 12px;
        font-weight: 400;
        color: var(--pnkx-text-muted);
    }

    &__add {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        min-height: 36px;
        padding: 0 14px;
        border: none;
        border-radius: 999px;
        background: var(--pnkx-primary);
        color: var(--pnkx-text-inverse);
        font-size: 12px;
        font-weight: 600;

        &:active { opacity: 0.85; }
    }

    &__empty {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 8px;
        padding: 16px 0 14px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }
}

.book-excerpt {
    padding: 10px 0;
    border-top: 1px solid var(--pnkx-border-soft);

    &__content {
        font-size: 14px;
        line-height: 1.7;
        color: var(--pnkx-text);
        white-space: pre-wrap;
        word-break: break-all;
    }

    &__note {
        margin-top: 6px;
        font-size: 12px;
        line-height: 1.6;
        color: var(--pnkx-text-secondary);

        &::before {
            content: '感想：';
            color: var(--pnkx-text-muted);
        }
    }

    &__foot {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-top: 6px;
        font-size: 11px;
        color: var(--pnkx-text-muted);
    }

    &__ref {
        max-width: 45%;
        padding: 0 8px;
        border-radius: 999px;
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);
        line-height: 18px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__time {
        flex: 1;
    }

    &__actions {
        display: flex;
        gap: 12px;
    }

    &__btn {
        padding: 0;
        border: none;
        background: transparent;
        font-size: 12px;
        color: var(--pnkx-primary);

        &--danger { color: var(--pnkx-danger); }
    }
}

.excerpt-form {
    padding: 20px 0 16px;

    &__title {
        padding: 0 20px 12px;
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__actions {
        padding: 12px 16px calc(16px + env(safe-area-inset-bottom));
    }
}

/* 目录 */
.book-catalog {
    margin-top: 12px;
    background: var(--pnkx-surface);
    border-radius: 12px 12px 0 0;
    padding: 14px 12px 20px;

    &__header {
        border-bottom: 1px solid var(--pnkx-border-soft);
        padding-bottom: 10px;
    }

    &__search {
        padding: 0;
        background: transparent;
    }

    :deep(.van-search__content) {
        background: var(--pnkx-surface-muted);
    }
}

.book-chapter {
    display: flex;
    align-items: center;
    padding: 13px 0;
    border-bottom: 1px solid var(--pnkx-border-soft);

    &:last-child {
        border-bottom: none;
    }

    &:active {
        opacity: 0.75;
    }

    &--current {
        .book-chapter__name {
            color: var(--pnkx-primary);
            font-weight: 600;
        }

        .book-chapter__no {
            color: var(--pnkx-primary);
        }
    }

    &__no {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        width: 64px;
        flex-shrink: 0;
    }

    &__name {
        flex: 1;
        min-width: 0;
        font-size: 14px;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        margin-right: 8px;
    }

    &__words {
        font-size: 11px;
        color: var(--pnkx-text-muted);
        flex-shrink: 0;
        margin-right: 4px;
    }

    &__check {
        color: var(--pnkx-primary);
        flex-shrink: 0;
    }
}
</style>

<template>
    <div class="app-container article-message-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">文章评论管理</h1>
                <p class="pnkx-page-head__desc">按文章维度查阅与删除评论，删除前需二次确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Back" size="small" @click="goBack">返回文章详情</el-button>
            </div>
        </header>
        <div class="message-board-main">
            <admin-message-board :articleId="articleId" messageType="0" />
        </div>
    </div>
</template>

<script>
export default {
    name: 'ArticleMessage',
    data() {
        return {
            articleId: this.$route.query.articleId
        }
    },
    methods: {
        goBack() {
            this.$router.push({ name: 'articledetails', query: { adminArticleId: this.articleId } })
        }
    }
}
</script>

<style lang="scss" scoped>
.article-message-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.message-board-main {
    min-width: 0;
}

@media (max-width: 991.98px) {
    .article-message-page {
        padding: 16px;
    }
}
</style>

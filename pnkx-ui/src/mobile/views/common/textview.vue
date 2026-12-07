<template>
    <div class="m-page textview-page">
        <div class="textview-shell">
            <article class="m-card textview-card">
                <h1 class="textview-title">{{ title }}</h1>
                <div v-if="content" class="m-rich-content textview-body">{{ content }}</div>
                <div v-else class="textview-empty">暂无可显示的文本内容</div>
            </article>
        </div>
    </div>
</template>

<script>
export default {
    name: 'MTextview',
    computed: {
        title() {
            return String(this.$route.query.title || '详情')
        },
        content() {
            return String(this.$route.query.content || '')
        }
    }
}
</script>

<style lang="scss" scoped>
.textview-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.textview-card {
    padding: 18px 16px;
}

.textview-title {
    margin: 0 0 12px;
    font-size: 17px;
    font-weight: 600;
    line-height: 1.4;
    color: var(--pnkx-text);
}

.textview-body {
    white-space: pre-wrap;
    word-break: break-word;
    line-height: 1.75;
    font-size: 14px;
    color: var(--pnkx-text-secondary);
}

.textview-empty {
    padding: 20px 0;
    text-align: center;
    font-size: 13px;
    color: var(--pnkx-text-muted);
}
</style>

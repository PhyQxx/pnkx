<template>
    <div class="app-container message-board-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">留言板管理</h1>
                <p class="pnkx-page-head__desc">查阅并管理站点留言板记录，严格沿用查阅与删除口径</p>
            </div>
        </header>
        <div class="message-board-main">
            <admin-message-board messageType="1" />
        </div>
    </div>
</template>

<script>
export default {
    name: 'MessageBoardManage'
}
</script>

<style lang="scss" scoped>
.message-board-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.message-board-main {
    min-width: 0;
}

@media (max-width: 991.98px) {
    .message-board-page {
        padding: 16px;
    }
}
</style>

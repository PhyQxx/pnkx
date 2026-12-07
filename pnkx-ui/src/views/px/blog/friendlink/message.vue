<template>
    <div class="app-container friendlink-message-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">友链留言管理</h1>
                <p class="pnkx-page-head__desc">查阅并管理友链页留言，严格沿用查阅与删除口径</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Back" size="small" @click="goBack">返回友链管理</el-button>
            </div>
        </header>
        <div class="message-board-main">
            <admin-message-board messageType="3" />
        </div>
    </div>
</template>

<script>
export default {
    name: 'FriendlinkMessage',
    methods: {
        goBack() {
            this.$router.push({ name: 'Friendlink' })
        }
    }
}
</script>

<style lang="scss" scoped>
.friendlink-message-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.message-board-main {
    min-width: 0;
}

@media (max-width: 991.98px) {
    .friendlink-message-page {
        padding: 16px;
    }
}
</style>

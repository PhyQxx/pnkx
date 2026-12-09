<template>
    <div class="app-container message-board-page">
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

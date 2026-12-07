<template>
    <main class="error-page error-401">
        <section class="error-card" role="alert">
            <div class="error-badge">
                <el-icon aria-hidden="true"><Lock /></el-icon>
                <span>权限不足 · 401</span>
            </div>
            <div class="error-code pnkx-tabular" aria-hidden="true">401</div>
            <h1 class="error-title">当前账号无访问权限</h1>
            <p class="error-description">
                当前账号未获得该页面的访问或操作权限。如需开通，请联系管理员调整角色与数据范围。
            </p>
            <div class="error-actions">
                <router-link to="/index" class="action-link">
                    <el-button type="primary" size="large" icon="HomeFilled">
                        返回工作台
                    </el-button>
                </router-link>
                <el-button size="large" icon="Back" @click="back">
                    返回上一页
                </el-button>
            </div>
        </section>
    </main>
</template>

<script>
export default {
    name: 'Page401',
    methods: {
        back() {
            if (this.$route.query.noGoBack || window.history.length <= 1) {
                this.$router.push({ path: '/index' })
            } else {
                this.$router.go(-1)
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.error-page {
    min-height: 100vh;
    display: flex;
    align-items: center;
    justify-content: center;
    background: var(--pnkx-bg);
    color: var(--pnkx-text);
    padding: 24px 16px;
    overflow-x: clip;

    .error-card {
        width: 100%;
        max-width: 500px;
        text-align: center;
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        padding: 36px 28px;
    }

    .error-badge {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        padding: 4px 12px;
        border-radius: 999px;
        background: var(--pnkx-warning-soft);
        color: var(--pnkx-warning);
        font-size: 13px;
        font-weight: 600;
        margin-bottom: 14px;
    }

    .error-code {
        font-size: 64px;
        font-weight: 700;
        line-height: 1.1;
        color: var(--pnkx-warning);
        margin-bottom: 12px;
    }

    .error-title {
        font-size: 22px;
        font-weight: 650;
        color: var(--pnkx-text);
        margin: 0 0 10px;
        line-height: 1.3;
    }

    .error-description {
        font-size: 14px;
        color: var(--pnkx-text-secondary);
        line-height: 1.65;
        margin: 0 0 24px;
    }

    .error-actions {
        display: flex;
        flex-wrap: wrap;
        gap: 12px;
        justify-content: center;

        .action-link {
            display: inline-flex;
        }

        .el-button {
            min-width: 132px;
            min-height: 44px;
        }
    }
}

@media screen and (max-width: 600px) {
    .error-page {
        .error-card {
            padding: 28px 20px;
        }

        .error-code {
            font-size: 52px;
        }

        .error-actions {
            flex-direction: column;

            .action-link,
            .el-button {
                width: 100%;
            }
        }
    }
}
</style>

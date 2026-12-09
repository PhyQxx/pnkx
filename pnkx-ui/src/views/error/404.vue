<template>
    <main class="error-page error-404">
        <section class="error-card">
            <div class="error-badge">
                <el-icon aria-hidden="true"><QuestionFilled /></el-icon>
                <span>页面不存在 · 404</span>
            </div>
            <div class="error-code pnkx-tabular" aria-hidden="true">404</div>
            <h1 class="error-title">找不到这个页面</h1>
            <p class="error-description">
                您访问的地址可能已变更或被移除。请确认路径是否正确，或直接返回工作台继续操作。
            </p>
            <div class="error-actions">
                <router-link to="/index" class="action-link">
                    <el-button type="primary" size="large" icon="HomeFilled">
                        返回工作台
                    </el-button>
                </router-link>
                <el-button size="large" icon="Back" @click="goBack">
                    返回上一页
                </el-button>
            </div>
        </section>
    </main>
</template>

<script>
export default {
    name: 'Page404',
    methods: {
        goBack() {
            if (window.history.length > 1) {
                this.$router.go(-1)
            } else {
                this.$router.push('/index')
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
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 13px;
        font-weight: 600;
        margin-bottom: 14px;
    }

    .error-code {
        font-size: 64px;
        font-weight: 700;
        line-height: 1.1;
        color: var(--pnkx-primary);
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

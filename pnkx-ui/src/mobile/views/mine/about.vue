<template>
    <div class="m-page about-page">
        <div class="about-shell">
            <section class="about-brand-card">
                <img class="about-brand__logo" src="@/mobile/assets/images/logo200.png" alt="Pei你看雪 Logo">
                <div class="about-brand__name">Pei你看雪</div>
                <div class="about-brand__slogan">陪伴你的生活每一天</div>
                <span class="about-brand__badge">轻暖生活工作台 · v{{ version }}</span>
            </section>

            <van-cell-group :border="false" class="m-cell-card about-list">
                <van-cell title="版本信息" :value="version" class="about-cell" />
                <van-cell title="官方邮箱" value="pnkx0930@foxmail.com" class="about-cell" />
                <van-cell title="服务热线" value="15006732580" class="about-cell" />
                <van-cell title="官方网站" is-link class="about-cell" @click="openSite">
                    <template #value>
                        <span class="about-site">{{ siteUrl }}</span>
                    </template>
                </van-cell>
            </van-cell-group>

            <div class="about-copyright">Copyright © {{ year }} pnkx.top All Rights Reserved.</div>
        </div>
    </div>
</template>

<script>
import { appVersion, siteUrl } from '@/mobile/utils/version'

export default {
    name: 'MMineAbout',
    data() {
        return {
            version: appVersion,
            siteUrl,
            year: new Date().getFullYear()
        }
    },
    methods: {
        openSite() {
            window.open(this.siteUrl, '_blank', 'noopener,noreferrer')
        }
    }
}
</script>

<style lang="scss" scoped>
.about-page {
    min-height: calc(100vh - 46px);
    background: var(--pnkx-bg);
}

.about-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.about-brand-card {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
    padding: 28px 20px 24px;
    margin-bottom: 14px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-top: 4px solid var(--pnkx-primary);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-sm);
}

.about-brand {
    &__logo {
        width: 72px;
        height: 72px;
        border-radius: 18px;
        border: 1px solid var(--pnkx-border);
        box-shadow: var(--pnkx-shadow-sm);
    }

    &__name {
        margin-top: 6px;
        font-size: 20px;
        font-weight: 700;
        color: var(--pnkx-text);
    }

    &__slogan {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
    }

    &__badge {
        margin-top: 4px;
        padding: 3px 10px;
        border-radius: 999px;
        font-size: 12px;
        font-weight: 600;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
    }
}

.about-cell {
    min-height: 48px;
    align-items: center;
}

.about-site {
    color: var(--pnkx-primary);
    font-weight: 500;
}

.about-copyright {
    text-align: center;
    padding: 24px 0 16px;
    font-size: 11px;
    color: var(--pnkx-text-muted);
}
</style>

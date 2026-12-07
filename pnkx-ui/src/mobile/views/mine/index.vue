<template>
    <div class="mine-page">
        <div class="mine-container">
            <!-- 方向 C 高对比表面头卡（禁止暗色亮底叠白字） -->
            <section class="mine-header-card">
                <div class="mine-header__navbar">
                    <span class="mine-header__title">我的</span>
                    <button
                        type="button"
                        class="mine-header__setting"
                        aria-label="应用设置"
                        @click="handleToSetting"
                    >
                        <van-icon name="setting-o" />
                    </button>
                </div>
                <div class="mine-header__content">
                    <div class="mine-header__user">
                        <button
                            type="button"
                            class="mine-header__avatar"
                            aria-label="修改头像"
                            @click="handleToAvatar"
                        >
                            <img v-if="avatar" :src="avatar" alt="用户头像">
                            <van-icon v-else name="user-o" class="mine-header__avatar-placeholder" />
                        </button>
                        <div class="mine-header__meta">
                            <div v-if="!name" class="mine-header__login-tip" @click="handleToLogin">点击登录</div>
                            <template v-else>
                                <div class="mine-header__name" @click="handleToInfo">{{ displayName }}</div>
                                <div class="mine-header__desc">记录生活，陪伴每一刻</div>
                                <div class="mine-header__companionship">Pei你看雪 · 温柔陪伴每一天</div>
                            </template>
                        </div>
                    </div>
                    <button
                        type="button"
                        class="mine-header__info-link"
                        aria-label="查看个人信息"
                        @click="handleToInfo"
                    >
                        <span>个人信息</span>
                        <van-icon name="arrow" />
                    </button>
                </div>

                <!-- 快捷外观与空间状态条 -->
                <div class="mine-quick-strip">
                    <button type="button" class="mine-quick-chip" @click="handleToggleTheme">
                        <van-icon :name="isDark ? 'bulb-o' : 'closed-eye'" />
                        <span>{{ isDark ? '深色护眼' : '轻暖亮色' }}</span>
                    </button>
                    <button type="button" class="mine-quick-chip" @click="handleToSetting">
                        <van-icon name="desktop-o" />
                        <span>{{ modeChipLabel }}</span>
                    </button>
                    <button type="button" class="mine-quick-chip" @click="handleToFamily">
                        <van-icon name="friends-o" />
                        <span>家庭与情侣空间</span>
                    </button>
                </div>
            </section>

            <!-- 菜单卡片 -->
            <div class="mine-menu">
                <van-cell-group :border="false" class="m-cell-card">
                    <van-cell is-link class="mine-menu__cell" @click="handleToEditInfo">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--pink"><van-icon name="edit" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">编辑资料</div>
                            <div class="mine-menu__desc">修改昵称、联系方式与个人资料</div>
                        </template>
                    </van-cell>
                    <van-cell is-link class="mine-menu__cell" @click="handleToFamily">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--blue"><van-icon name="friends-o" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">家庭与情侣空间</div>
                            <div class="mine-menu__desc">管理共享域成员与协作权限</div>
                        </template>
                    </van-cell>
                    <van-cell is-link class="mine-menu__cell" @click="handleToSetting">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--green"><van-icon name="setting-o" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">应用设置</div>
                            <div class="mine-menu__desc">明暗主题、PC/移动模式切换与账号安全</div>
                        </template>
                    </van-cell>
                    <van-cell is-link class="mine-menu__cell" @click="handleHelp">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--blue"><van-icon name="question-o" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">常见问题</div>
                            <div class="mine-menu__desc">查看使用帮助与常见问题解答</div>
                        </template>
                    </van-cell>
                    <van-cell is-link class="mine-menu__cell" @click="handleAbout">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--pink"><van-icon name="like-o" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">关于我们</div>
                            <div class="mine-menu__desc">了解 Pei你看雪 的故事</div>
                        </template>
                    </van-cell>
                    <van-cell v-if="!standalone" is-link class="mine-menu__cell" @click="handleInstall">
                        <template #icon><span class="mine-menu__icon mine-menu__icon--blue"><van-icon name="apps-o" /></span></template>
                        <template #title>
                            <div class="mine-menu__title">安装到桌面</div>
                            <div class="mine-menu__desc">把 Pei你看雪 装成手机应用</div>
                        </template>
                    </van-cell>
                </van-cell-group>
            </div>

            <!-- 退出登录 -->
            <div v-if="name" class="mine-logout">
                <van-button block round type="danger" plain class="mine-logout__btn" @click="handleLogout">
                    退出登录
                </van-button>
            </div>

            <!-- 版本 -->
            <div class="mine-footer">Pei你看雪 v{{ version }}</div>
        </div>
    </div>
</template>

<script>
import { appVersion } from '@/mobile/utils/version'
import { mConfirm, mSuccess, showDialog } from '@/mobile/utils/ui'
import { canPromptInstall, isIOS, isStandalone, promptInstall } from '@/mobile/utils/pwa'
import { getForcedMode, MODE_MOBILE, MODE_PC } from '@/utils/device'

export default {
    name: 'MMine',
    data() {
        return {
            version: appVersion,
            standalone: isStandalone()
        }
    },
    computed: {
        name() {
            return this.$store.state.user.name
        },
        displayName() {
            return this.$store.getters.nickName || this.$store.state.user.name
        },
        avatar() {
            return this.$store.state.user.avatar
        },
        isDark() {
            return this.$store.state.app.theme === 'dark'
        },
        modeChipLabel() {
            const forced = getForcedMode()
            if (forced === MODE_MOBILE) return '强制移动版'
            if (forced === MODE_PC) return '强制电脑版'
            return '自动端形态'
        }
    },
    methods: {
        handleToggleTheme() {
            this.$store.dispatch('app/toggleTheme')
        },
        handleToInfo() {
            if (!this.name) { this.handleToLogin(); return }
            this.$router.push('/m/mine/info')
        },
        handleToEditInfo() {
            if (!this.name) { this.handleToLogin(); return }
            this.$router.push('/m/mine/info/edit')
        },
        handleToSetting() {
            this.$router.push('/m/mine/setting')
        },
        handleToFamily() {
            if (!this.name) { this.handleToLogin(); return }
            this.$router.push('/m/mine/setting/family')
        },
        handleToAvatar() {
            if (!this.name) { this.handleToLogin(); return }
            this.$router.push('/m/mine/avatar')
        },
        handleToLogin() {
            this.$router.replace('/login')
        },
        handleHelp() {
            this.$router.push('/m/mine/help')
        },
        handleAbout() {
            this.$router.push('/m/mine/about')
        },
        async handleInstall() {
            if (canPromptInstall()) {
                const outcome = await promptInstall()
                if (outcome === 'accepted') mSuccess('安装成功，可从桌面打开')
                return
            }
            showDialog({
                title: '添加到主屏幕',
                message: isIOS()
                    ? '1. 点击 Safari 底部工具栏的「分享」按钮<br>2. 选择「添加到主屏幕」<br>3. 点击右上角「添加」即可'
                    : '当前浏览器不支持一键安装，<br>可使用 Chrome / Edge / Safari 打开本站，<br>在浏览器菜单中选择「添加到主屏幕」。',
                allowHtml: true,
                confirmButtonText: '知道了'
            })
        },
        async handleLogout() {
            try {
                await mConfirm('系统提示', '确定注销并退出系统吗？')
            } catch (e) {
                return
            }
            await this.$store.dispatch('LogOut')
            mSuccess('已退出登录')
            this.$router.replace('/login')
        }
    }
}
</script>

<style lang="scss" scoped>
.mine-page {
    min-height: 100vh;
    padding: 12px 12px 28px;
    background: var(--pnkx-bg);
}

.mine-container {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.mine-header-card {
    padding: 16px 16px 14px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-left: 4px solid var(--pnkx-primary);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-sm);
}

.mine-header {
    &__navbar {
        display: flex;
        align-items: center;
        justify-content: space-between;
        margin-bottom: 14px;
    }

    &__title {
        font-size: 20px;
        font-weight: 700;
        color: var(--pnkx-text);
    }

    &__setting {
        min-width: 44px;
        min-height: 44px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 18px;
        display: flex;
        align-items: center;
        justify-content: center;
        cursor: pointer;

        &:active {
            opacity: 0.8;
        }
    }

    &__content {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
    }

    &__user {
        display: flex;
        align-items: center;
        flex: 1;
        min-width: 0;
    }

    &__avatar {
        width: 60px;
        height: 60px;
        padding: 0;
        flex-shrink: 0;
        border-radius: 50%;
        border: 2px solid var(--pnkx-border);
        background: var(--pnkx-primary-soft);
        overflow: hidden;
        display: flex;
        align-items: center;
        justify-content: center;
        cursor: pointer;

        img {
            width: 100%;
            height: 100%;
            object-fit: cover;
        }
    }

    &__avatar-placeholder {
        font-size: 26px;
        color: var(--pnkx-primary);
    }

    &__meta {
        margin-left: 12px;
        flex: 1;
        min-width: 0;
    }

    &__name {
        font-size: 18px;
        font-weight: 700;
        color: var(--pnkx-text);
        line-height: 1.3;
    }

    &__login-tip {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-primary);
    }

    &__desc {
        margin-top: 3px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__companionship {
        margin-top: 4px;
        font-size: 11px;
        color: var(--pnkx-primary);
    }

    &__info-link {
        flex-shrink: 0;
        min-height: 44px;
        display: inline-flex;
        align-items: center;
        gap: 2px;
        background: var(--pnkx-primary-soft);
        border: 1px solid var(--pnkx-border);
        border-radius: 999px;
        padding: 0 12px;
        font-size: 12px;
        font-weight: 600;
        color: var(--pnkx-primary);
        cursor: pointer;
    }
}

.mine-quick-strip {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 14px;
    padding-top: 12px;
    border-top: 1px solid var(--pnkx-border-soft);
}

.mine-quick-chip {
    min-height: 44px;
    padding: 0 12px;
    border-radius: 10px;
    border: 1px solid var(--pnkx-border);
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text);
    font-size: 12px;
    font-weight: 500;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    cursor: pointer;

    &:active {
        border-color: var(--pnkx-primary);
        color: var(--pnkx-primary);
    }
}

.mine-menu {
    margin-top: 14px;
}

.mine-menu__cell {
    min-height: 56px;
    align-items: center;
}

.mine-menu__icon {
    width: 38px;
    height: 38px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-right: 10px;
    font-size: 17px;

    &--blue { background: var(--pnkx-info-soft); color: var(--pnkx-info); }
    &--pink { background: var(--pnkx-danger-soft); color: var(--pnkx-danger); }
    &--green { background: var(--pnkx-success-soft); color: var(--pnkx-success); }
}

.mine-menu__title {
    font-size: 15px;
    font-weight: 500;
    color: var(--pnkx-text);
    line-height: 1.3;
}

.mine-menu__desc {
    font-size: 12px;
    color: var(--pnkx-text-muted);
    margin-top: 3px;
    line-height: 1.3;
}

.mine-logout {
    margin-top: 20px;

    &__btn {
        min-height: 44px;
    }
}

.mine-footer {
    text-align: center;
    padding: 20px 0 8px;
    font-size: 11px;
    color: var(--pnkx-text-muted);
}
</style>

<template>
    <div class="m-page setting-page">
        <!-- 外观与显示模式 -->
        <div class="m-section-title setting-section-title">外观与显示</div>
        <van-cell-group inset :border="false" class="m-cell-card">
            <van-cell title="深色模式" :label="isDark ? '当前：深色护眼主题' : '当前：亮色轻暖主题'" center>
                <template #right-icon>
                    <van-switch :model-value="isDark" size="24px" @update:model-value="toggleTheme" />
                </template>
            </van-cell>
            <div class="mode-switcher">
                <div class="mode-switcher__head">
                    <span class="mode-switcher__title">端形态模式</span>
                    <span class="mode-switcher__badge">{{ currentModeLabel }}</span>
                </div>
                <div class="mode-switcher__desc">
                    可根据屏幕自动切换，或在平板/电脑上强制使用移动版或电脑版。
                </div>
                <div class="mode-switcher__options" role="radiogroup" aria-label="端形态模式">
                    <button
                        v-for="opt in modeOptions"
                        :key="opt.key"
                        type="button"
                        class="mode-switcher__btn"
                        :class="{ 'is-active': selectedMode === opt.key }"
                        :aria-pressed="String(selectedMode === opt.key)"
                        @click="applyMode(opt.key)"
                    >
                        {{ opt.label }}
                    </button>
                </div>
            </div>
        </van-cell-group>

        <!-- 账户与空间 -->
        <div class="m-section-title setting-section-title">账户与空间</div>
        <van-cell-group inset :border="false" class="m-cell-card">
            <van-cell title="修改密码" is-link class="setting-row" @click="$router.push('/m/mine/pwd')" />
            <van-cell title="家庭与情侣空间" is-link class="setting-row" @click="$router.push('/m/mine/setting/family')" />
            <van-cell title="知识问答" is-link class="setting-row" @click="$router.push('/m/ai/knowledge')" />
            <van-cell title="AI 偏好" label="饮食口味、阅读目标等，确认后注入回复" is-link class="setting-row" @click="$router.push('/m/mine/ai-preference')" />
            <van-cell title="提醒渠道与免打扰" is-link class="setting-row" @click="$router.push('/m/reminder/settings')" />
            <van-cell title="清理缓存" label="保留登录态、主题与形态偏好" is-link class="setting-row" @click="clearCache" />
        </van-cell-group>

        <div class="setting-logout">
            <van-button block round type="danger" plain class="setting-logout__btn" @click="handleLogout">
                退出登录
            </van-button>
        </div>

        <div class="m-text-muted setting-footer">Pei你看雪 v{{ version }}</div>
    </div>
</template>

<script>
import { appVersion } from '@/mobile/utils/version'
import { getForcedMode, setForcedMode, resolveMode, MODE_PC, MODE_MOBILE } from '@/utils/device'
import { mConfirm, mSuccess } from '@/mobile/utils/ui'

// 清理缓存时保留的键（登录态/主题/形态偏好）
const KEEP_KEYS = ['Admin-Token', 'App-Theme', 'pnkx-force-mode']

export default {
    name: 'MMineSetting',
    data() {
        return {
            version: appVersion,
            forcedMode: getForcedMode(),
            modeOptions: [
                { key: 'auto', label: '恢复自动' },
                { key: MODE_MOBILE, label: '强制移动版' },
                { key: MODE_PC, label: '切换电脑版' }
            ]
        }
    },
    computed: {
        isDark() {
            return this.$store.state.app.theme === 'dark'
        },
        selectedMode() {
            return this.forcedMode || 'auto'
        },
        currentModeLabel() {
            if (this.forcedMode === MODE_PC) return '强制电脑版'
            if (this.forcedMode === MODE_MOBILE) return '强制移动版'
            return resolveMode() === MODE_MOBILE ? '自动（当前移动版）' : '自动（当前电脑版）'
        }
    },
    methods: {
        toggleTheme(value) {
            if (value !== this.isDark) {
                this.$store.dispatch('app/toggleTheme')
            }
        },
        applyMode(modeKey) {
            if (modeKey === 'auto') {
                setForcedMode(null)
                this.forcedMode = null
                mSuccess('已恢复自动适配')
                if (resolveMode() === MODE_PC) {
                    this.$router.replace('/index')
                }
                return
            }
            if (modeKey === MODE_MOBILE) {
                setForcedMode(MODE_MOBILE)
                this.forcedMode = MODE_MOBILE
                mSuccess('已切换为强制移动版')
                return
            }
            if (modeKey === MODE_PC) {
                setForcedMode(MODE_PC)
                this.forcedMode = MODE_PC
                this.$router.replace('/index')
            }
        },
        async clearCache() {
            try {
                await mConfirm('清理缓存', '将清除本地菜单等缓存数据，不影响登录状态，确认清理？')
            } catch (e) {
                return
            }
            Object.keys(localStorage).filter(key => !KEEP_KEYS.includes(key)).forEach(key => {
                localStorage.removeItem(key)
            })
            sessionStorage.clear()
            mSuccess('缓存已清理')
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
.setting-page {
    padding-bottom: 32px;
}

.setting-section-title {
    margin-top: 8px;
}

.setting-row {
    min-height: 48px;
    align-items: center;
}

.mode-switcher {
    padding: 12px 16px 14px;
    border-top: 1px solid var(--pnkx-border-soft);

    &__head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__title {
        font-size: 14px;
        font-weight: 500;
        color: var(--pnkx-text);
    }

    &__badge {
        font-size: 12px;
        padding: 2px 8px;
        border-radius: 999px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-weight: 600;
    }

    &__desc {
        margin-top: 4px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        line-height: 1.5;
    }

    &__options {
        display: grid;
        grid-template-columns: repeat(3, minmax(0, 1fr));
        gap: 8px;
        margin-top: 10px;
    }

    &__btn {
        min-height: 44px;
        padding: 0 8px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 13px;
        font-weight: 500;
        cursor: pointer;
        transition: border-color 0.16s, background-color 0.16s, color 0.16s;

        &.is-active {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
            font-weight: 600;
        }
    }
}

.setting-logout {
    margin-top: 20px;
    padding: 0 4px;

    &__btn {
        min-height: 44px;
    }
}

.setting-footer {
    text-align: center;
    padding-top: 16px;
}
</style>

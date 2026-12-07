<template>
    <div class="m-page info-page">
        <div class="info-shell">
            <div v-if="loadError" class="m-card info-error">
                <p class="info-error__text">{{ loadError }}</p>
                <van-button type="primary" size="small" round @click="loadProfile">重新加载</van-button>
            </div>

            <div v-else-if="loading" class="m-card info-loading">
                <van-loading size="22px" color="var(--pnkx-primary)">加载个人资料…</van-loading>
            </div>

            <template v-else-if="user">
                <div class="info-head-bar">
                    <span class="m-section-title" style="margin: 0">个人资料（敏感项默认脱敏）</span>
                    <button
                        type="button"
                        class="info-reveal-btn"
                        @click="showSensitive = !showSensitive"
                    >{{ showSensitive ? '隐藏明文' : '显示明文' }}</button>
                </div>

                <van-cell-group :border="false" class="m-cell-card">
                    <van-cell title="昵称" :value="user.nickName || '-'" class="info-cell" />
                    <van-cell title="手机" :value="displayPhone" class="info-cell" />
                    <van-cell title="邮箱" :value="displayEmail" class="info-cell" />
                    <van-cell title="岗位" class="info-cell">
                        <template #value>
                            <span v-for="(post, index) in (postGroup || [])" :key="index">
                                {{ post }}{{ index < postGroup.length - 1 ? '、' : '' }}
                            </span>
                            <span v-if="!postGroup || !postGroup.length">-</span>
                        </template>
                    </van-cell>
                    <van-cell title="角色" class="info-cell">
                        <template #value>
                            <span v-for="(role, index) in roleGroup" :key="index">
                                {{ role }}{{ index < roleGroup.length - 1 ? '、' : '' }}
                            </span>
                            <span v-if="!roleGroup.length">-</span>
                        </template>
                    </van-cell>
                    <van-cell title="创建日期" :value="user.createTime || '-'" class="info-cell" />
                </van-cell-group>

                <div class="m-sticky-actions info-actions">
                    <van-button type="primary" round block class="info-actions__btn" @click="$router.push('/m/mine/info/edit')">
                        编辑资料
                    </van-button>
                </div>
            </template>
        </div>
    </div>
</template>

<script>
import { getUserProfile } from '@/api/system/user'

export default {
    name: 'MMineInfo',
    data() {
        return {
            loading: true,
            loadError: '',
            showSensitive: false,
            user: null,
            roleGroup: [],
            postGroup: []
        }
    },
    computed: {
        displayPhone() {
            const p = this.user && this.user.phonenumber
            if (!p) return '-'
            if (this.showSensitive || p.length < 7) return p
            return `${p.slice(0, 3)}****${p.slice(-4)}`
        },
        displayEmail() {
            const e = this.user && this.user.email
            if (!e) return '-'
            if (this.showSensitive || !e.includes('@')) return e
            const [name, domain] = e.split('@')
            const prefix = name.length <= 2 ? name[0] || '*' : name.slice(0, 2)
            return `${prefix}***@${domain}`
        }
    },
    mounted() {
        this.loadProfile()
    },
    methods: {
        loadProfile() {
            this.loading = true
            this.loadError = ''
            getUserProfile().then(response => {
                this.user = response.data || {}
                this.roleGroup = (response.roleGroup || '').split(',').filter(Boolean)
                this.postGroup = (response.postGroup || '').split(',').filter(Boolean)
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = '个人资料加载失败，请稍后重试'
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.info-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.info-head-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    margin-bottom: 8px;
}

.info-reveal-btn {
    min-height: 44px;
    padding: 0 12px;
    border: 1px solid var(--pnkx-border);
    border-radius: 999px;
    background: var(--pnkx-surface);
    color: var(--pnkx-primary);
    font-size: 12px;
    font-weight: 600;
    cursor: pointer;
}

.info-cell {
    min-height: 48px;
    align-items: center;
}

.info-loading,
.info-error {
    text-align: center;
    padding: 28px 16px;
}

.info-error__text {
    margin: 0 0 12px;
    font-size: 13px;
    color: var(--pnkx-danger);
}

.info-actions__btn {
    min-height: 44px;
}
</style>

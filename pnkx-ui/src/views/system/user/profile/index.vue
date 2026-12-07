<template>
    <div class="app-container profile-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">个人中心</h1>
                <p class="pnkx-page-head__desc">管理个人头像、基础资料与登录密码；手机端可前往「我的 / 应用设置」切换明暗主题与端形态</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button size="small" plain icon="Cellphone" @click="goMobileMine">移动版个人中心</el-button>
            </div>
        </header>

        <el-alert
            v-if="loadError"
            :title="loadError"
            type="error"
            show-icon
            :closable="false"
            class="pnkx-state-banner"
        >
            <template #default>
                <el-button size="small" type="primary" plain @click="getUser">重试加载</el-button>
            </template>
        </el-alert>

        <el-row :gutter="20" v-loading="loading">
            <el-col :xs="24" :sm="24" :md="8" class="profile-col">
                <el-card shadow="never" class="box-card">
                    <template #header>
                        <div class="card-head">
                            <span>个人信息</span>
                            <el-button size="small" link type="primary" @click="showSensitive = !showSensitive">
                                {{ showSensitive ? '隐藏敏感信息' : '显示明文' }}
                            </el-button>
                        </div>
                    </template>
                    <div>
                        <div class="text-center">
                            <userAvatar :user="user"/>
                        </div>
                        <ul class="list-group list-group-striped">
                            <li class="list-group-item">
                                <svg-icon icon-class="user"/>
                                <span>用户名称</span>
                                <div class="pull-right">{{ user.userName || '-' }}</div>
                            </li>
                            <li class="list-group-item">
                                <svg-icon icon-class="phone"/>
                                <span>手机号码</span>
                                <div class="pull-right is-mono">{{ displayPhone }}</div>
                            </li>
                            <li class="list-group-item">
                                <svg-icon icon-class="email"/>
                                <span>用户邮箱</span>
                                <div class="pull-right is-mono">{{ displayEmail }}</div>
                            </li>
                            <li class="list-group-item">
                                <svg-icon icon-class="tree"/>
                                <span>所属部门</span>
                                <div class="pull-right" v-if="user.dept">{{ user.dept.deptName }} / {{ postGroup || '-' }}</div>
                                <div class="pull-right" v-else>-</div>
                            </li>
                            <li class="list-group-item">
                                <svg-icon icon-class="peoples"/>
                                <span>所属角色</span>
                                <div class="pull-right">{{ roleGroup || '-' }}</div>
                            </li>
                            <li class="list-group-item">
                                <svg-icon icon-class="date"/>
                                <span>创建日期</span>
                                <div class="pull-right is-mono">{{ user.createTime || '-' }}</div>
                            </li>
                        </ul>
                    </div>
                </el-card>
            </el-col>
            <el-col :xs="24" :sm="24" :md="16" class="profile-col">
                <el-card shadow="never">
                    <template #header>
                        <span>基本资料与安全设置</span>
                    </template>
                    <el-tabs v-model="activeTab">
                        <el-tab-pane label="基本资料" name="userinfo">
                            <userInfo :user="user"/>
                        </el-tab-pane>
                        <el-tab-pane label="修改密码" name="resetPwd">
                            <resetPwd :user="user"/>
                        </el-tab-pane>
                    </el-tabs>
                </el-card>
            </el-col>
        </el-row>
    </div>
</template>

<script>
import userAvatar from './userAvatar.vue'
import userInfo from './userInfo.vue'
import resetPwd from './resetPwd.vue'
import { getUserProfile } from '@/api/system/user'
import { setForcedMode, MODE_MOBILE } from '@/utils/device'

export default {
    name: 'Profile',
    components: { userAvatar, userInfo, resetPwd },
    data() {
        return {
            loading: false,
            loadError: '',
            showSensitive: false,
            user: {},
            roleGroup: '',
            postGroup: '',
            activeTab: 'userinfo'
        }
    },
    computed: {
        displayPhone() {
            const p = this.user.phonenumber
            if (!p) return '-'
            if (this.showSensitive || p.length < 7) return p
            return `${p.slice(0, 3)}****${p.slice(-4)}`
        },
        displayEmail() {
            const e = this.user.email
            if (!e) return '-'
            if (this.showSensitive || !e.includes('@')) return e
            const [name, domain] = e.split('@')
            const prefix = name.length <= 2 ? name[0] || '*' : name.slice(0, 2)
            return `${prefix}***@${domain}`
        }
    },
    created() {
        this.getUser()
    },
    methods: {
        getUser() {
            this.loading = true
            this.loadError = ''
            getUserProfile().then(response => {
                this.user = response.data || {}
                this.roleGroup = response.roleGroup || ''
                this.postGroup = response.postGroup || ''
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = '个人资料加载失败，请稍后重试'
            })
        },
        goMobileMine() {
            setForcedMode(MODE_MOBILE)
            this.$router.push('/m/mine')
        }
    }
}
</script>

<style lang="scss" scoped>
.profile-page {
    padding: 20px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.profile-col {
    margin-bottom: 16px;
}

.card-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
}

:deep(.el-card) {
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    background: var(--pnkx-surface);

    .el-card__header {
        padding: 14px 18px;
        border-bottom: 1px solid var(--pnkx-border);
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    .el-card__body {
        padding: 18px;
    }
}

.text-center {
    text-align: center;
}

.list-group {
    padding: 0;
    margin: 16px 0 0;
    list-style: none;
}

.list-group-item {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 10px 8px;
    font-size: 13px;
    color: var(--pnkx-text-secondary);
    border-bottom: 1px solid var(--pnkx-border-soft);

    &:last-child {
        border-bottom: none;
    }

    .svg-icon {
        color: var(--pnkx-text-muted);
        flex-shrink: 0;
    }

    .pull-right {
        margin-left: auto;
        color: var(--pnkx-text);
        font-weight: 600;
        text-align: right;
        word-break: break-all;
    }

    .is-mono {
        font-variant-numeric: tabular-nums;
    }
}

@media (max-width: 991px) {
    .profile-page {
        padding: 14px;
    }
}
</style>

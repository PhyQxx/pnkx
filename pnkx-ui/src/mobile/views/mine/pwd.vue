<template>
    <div class="m-form pwd-page">
        <div class="pwd-shell">
            <van-cell-group inset :border="false" class="m-cell-card">
                <van-field v-model="form.oldPassword" type="password" label="旧密码" placeholder="请输入旧密码" show-password />
                <van-field v-model="form.newPassword" type="password" label="新密码" placeholder="请输入新密码" show-password />
                <van-field v-model="form.confirmPassword" type="password" label="确认密码" placeholder="请再次输入新密码" show-password />
            </van-cell-group>

            <div class="pwd-meta">
                <div class="pwd-tip m-text-muted">密码须为 6-20 位字母、数字或符号；保存失败时不会清空已填内容</div>
                <div v-if="form.newPassword" class="pwd-strength" role="status">
                    <span class="pwd-strength__label">当前强度：</span>
                    <span class="pwd-strength__badge" :class="`is-${passwordStrength.level}`">
                        {{ passwordStrength.label }}
                    </span>
                </div>
            </div>

            <div class="m-sticky-actions">
                <van-button type="primary" round block class="pwd-submit-btn" :loading="saving" @click="save">
                    保 存
                </van-button>
            </div>
        </div>
    </div>
</template>

<script>
import { updateUserPwd } from '@/api/system/user'
import { mError, mSuccess } from '@/mobile/utils/ui'

export default {
    name: 'MMinePwd',
    data() {
        return {
            saving: false,
            form: {
                oldPassword: '',
                newPassword: '',
                confirmPassword: ''
            }
        }
    },
    computed: {
        passwordStrength() {
            const val = this.form.newPassword || ''
            let score = 0
            if (val.length >= 8) score += 1
            if (/[a-z]/.test(val) && /[A-Z]/.test(val)) score += 1
            if (/\d/.test(val)) score += 1
            if (/[^A-Za-z0-9]/.test(val)) score += 1
            if (score <= 1) return { level: 'weak', label: '弱' }
            if (score <= 2) return { level: 'medium', label: '中' }
            return { level: 'strong', label: '强' }
        }
    },
    methods: {
        save() {
            const { oldPassword, newPassword, confirmPassword } = this.form
            if (!oldPassword) { mError('请输入旧密码'); return }
            if (!/^[A-Za-z0-9@#$%^&+~=!_]{6,20}$/.test(newPassword)) { mError('新密码须为 6-20 位字母、数字或符号'); return }
            if (newPassword !== confirmPassword) { mError('两次输入的密码不一致'); return }
            if (oldPassword === newPassword) { mError('新密码不能与旧密码相同'); return }
            this.saving = true
            updateUserPwd(oldPassword, newPassword).then(() => {
                mSuccess('修改成功，请重新登录')
                this.$store.dispatch('LogOut').then(() => {
                    this.$router.replace('/login')
                })
            }).catch(() => {
                // 失败保留所有有效输入项
            }).finally(() => {
                this.saving = false
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.pwd-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.pwd-meta {
    padding: 10px 20px;
}

.pwd-tip {
    font-size: 12px;
    line-height: 1.5;
}

.pwd-strength {
    margin-top: 8px;
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;

    &__label {
        color: var(--pnkx-text-secondary);
    }

    &__badge {
        padding: 2px 10px;
        border-radius: 999px;
        font-weight: 600;

        &.is-weak {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }

        &.is-medium {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        &.is-strong {
            background: var(--pnkx-success-soft);
            color: var(--pnkx-success);
        }
    }
}

.pwd-submit-btn {
    min-height: 44px;
}
</style>

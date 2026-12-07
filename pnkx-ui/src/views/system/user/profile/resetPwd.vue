<template>
    <el-form ref="form" :model="user" :rules="rules" label-width="86px">
        <el-form-item label="旧密码" prop="oldPassword">
            <el-input v-model="user.oldPassword" placeholder="请输入旧密码" type="password" show-password/>
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
            <el-input v-model="user.newPassword" placeholder="请输入 6-20 位新密码" type="password" show-password/>
            <div v-if="user.newPassword" class="pwd-strength">
                <span class="pwd-strength__label">密码强度：</span>
                <span class="pwd-strength__badge" :class="`is-${passwordStrength.level}`">{{ passwordStrength.label }}</span>
            </div>
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
            <el-input v-model="user.confirmPassword" placeholder="请再次输入新密码" type="password" show-password/>
        </el-form-item>
        <el-form-item>
            <el-button type="primary" size="small" :loading="submitting" @click="submit">保存密码</el-button>
            <el-button size="small" plain @click="close">关闭</el-button>
        </el-form-item>
    </el-form>
</template>

<script>
import { updateUserPwd } from '@/api/system/user'

export default {
    data() {
        const equalToPassword = (rule, value, callback) => {
            if (this.user.newPassword !== value) {
                callback(new Error('两次输入的密码不一致'))
            } else {
                callback()
            }
        }
        return {
            submitting: false,
            user: {
                oldPassword: '',
                newPassword: '',
                confirmPassword: ''
            },
            rules: {
                oldPassword: [
                    { required: true, message: '旧密码不能为空', trigger: ['blur', 'change'] }
                ],
                newPassword: [
                    { required: true, message: '新密码不能为空', trigger: ['blur', 'change'] },
                    { min: 6, max: 20, message: '长度须在 6 到 20 个字符之间', trigger: ['blur', 'change'] }
                ],
                confirmPassword: [
                    { required: true, message: '确认密码不能为空', trigger: ['blur', 'change'] },
                    { required: true, validator: equalToPassword, trigger: ['blur', 'change'] }
                ]
            }
        }
    },
    computed: {
        passwordStrength() {
            const val = this.user.newPassword || ''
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
        submit() {
            this.$refs['form'].validate(valid => {
                if (!valid) return
                this.submitting = true
                updateUserPwd(this.user.oldPassword, this.user.newPassword).then(() => {
                    this.msgSuccess('修改成功')
                    this.user.oldPassword = ''
                    this.user.newPassword = ''
                    this.user.confirmPassword = ''
                }).catch(() => {
                    // 失败保留已填项，避免重复输入
                }).finally(() => {
                    this.submitting = false
                })
            })
        },
        close() {
            this.$store.dispatch('tagsView/delView', this.$route)
            this.$router.push({ path: '/index' })
        }
    }
}
</script>

<style lang="scss" scoped>
.pwd-strength {
    margin-top: 6px;
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;

    &__label {
        color: var(--pnkx-text-secondary);
    }

    &__badge {
        padding: 1px 8px;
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
</style>

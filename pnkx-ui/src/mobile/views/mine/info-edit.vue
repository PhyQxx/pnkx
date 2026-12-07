<template>
    <div class="m-form info-edit-page">
        <div class="info-edit-shell">
            <div v-if="loadError" class="m-card info-edit-state">
                <p class="info-edit-state__err">{{ loadError }}</p>
                <van-button type="primary" size="small" round @click="loadProfile">重新加载</van-button>
            </div>

            <div v-else-if="loading" class="m-card info-edit-state">
                <van-loading size="22px" color="var(--pnkx-primary)">加载个人资料…</van-loading>
            </div>

            <template v-else>
                <van-cell-group inset :border="false" class="m-cell-card">
                    <van-field v-model="form.nickName" label="昵称" placeholder="请输入昵称" maxlength="30" />
                    <van-field v-model="form.phonenumber" label="手机" placeholder="请输入手机号" type="digit" maxlength="11" />
                    <van-field v-model="form.email" label="邮箱" placeholder="请输入邮箱" />
                    <van-field label="性别" readonly>
                        <template #input>
                            <van-radio-group v-model="form.sex" direction="horizontal">
                                <van-radio name="0">男</van-radio>
                                <van-radio name="1">女</van-radio>
                            </van-radio-group>
                        </template>
                    </van-field>
                </van-cell-group>

                <div class="m-sticky-actions">
                    <van-button type="primary" round block class="info-edit-btn" :loading="saving" @click="save">
                        保 存
                    </van-button>
                </div>
            </template>
        </div>
    </div>
</template>

<script>
import { getUserProfile, updateUserProfile } from '@/api/system/user'
import { mError, mSuccess } from '@/mobile/utils/ui'

export default {
    name: 'MMineInfoEdit',
    data() {
        return {
            loading: true,
            loadError: '',
            saving: false,
            form: {}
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
                this.form = response.data || {}
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = '个人资料加载失败，请重试'
            })
        },
        save() {
            if (!this.form.nickName) {
                mError('昵称不能为空')
                return
            }
            if (this.form.email && !/^[^@]+@[^@]+\.[^@]+$/.test(this.form.email)) {
                mError('邮箱格式不正确')
                return
            }
            this.saving = true
            updateUserProfile(this.form).then(() => {
                this.$store.commit('SET_NAME', this.form.nickName)
                mSuccess('修改成功')
                this.$router.back()
            }).catch(() => {
                // 保存失败保留已编辑表单内容
            }).finally(() => {
                this.saving = false
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.info-edit-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.info-edit-state {
    text-align: center;
    padding: 28px 16px;

    &__err {
        margin: 0 0 12px;
        font-size: 13px;
        color: var(--pnkx-danger);
    }
}

.info-edit-btn {
    min-height: 44px;
}
</style>

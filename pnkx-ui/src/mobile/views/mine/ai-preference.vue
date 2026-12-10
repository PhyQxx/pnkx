<template>
    <div class="m-page ai-preference">
        <van-nav-bar title="AI 偏好" left-arrow @click-left="$router.back()" />
        <div class="m-card preference-card">
            <div class="preference-row">
                <span>允许注入到 AI 回复</span>
                <van-switch v-model="injectionEnabled" size="20px" :loading="injectionSaving" @change="toggleInjection" />
            </div>
            <p class="preference-tip">偏好只在你确认后保存；删除后立即停止注入，但不从历史聊天原文移除。</p>
        </div>

        <div class="m-card preference-card">
            <div class="preference-list">
                <van-empty v-if="preferences.length === 0 && !loading" description="还没有已确认的偏好" />
                <div v-for="item in preferences" :key="item.id" class="preference-item">
                    <div class="preference-item__head">
                        <span class="preference-item__label">{{ item.label }}</span>
                        <van-tag plain type="primary">{{ item.expiresAt || '长期' }}</van-tag>
                    </div>
                    <div class="preference-item__value">{{ item.value }}</div>
                    <div class="preference-item__meta">确认于 {{ item.confirmedAt || '—' }}</div>
                    <div class="preference-item__actions">
                        <van-button size="small" plain type="primary" @click="openEdit(item)">编辑</van-button>
                        <van-button size="small" plain type="danger" @click="removePreference(item)">删除</van-button>
                    </div>
                </div>
            </div>
        </div>

        <div class="m-card preference-card">
            <van-form @submit="savePreference">
                <van-field v-model="keyRefLabel" is-link readonly label="偏好类型" placeholder="选择偏好类型"
                           @click="showKeyPicker = true" />
                <van-field v-model="form.value" rows="2" autosize type="textarea" maxlength="200" show-word-limit
                           label="内容" placeholder="例如：不太能吃辣" />
                <van-field label="有效期" placeholder="留空为长期" v-model="form.expiresAtText" readonly is-link
                           @click="showDatePicker = true" />
                <div class="preference-actions">
                    <van-button round block type="primary" native-type="submit" :loading="saving">保存偏好</van-button>
                </div>
            </van-form>
        </div>

        <van-popup v-model:show="showKeyPicker" position="bottom" round>
            <van-picker :columns="keyColumns" @confirm="onKeyPicked" @cancel="showKeyPicker = false" />
        </van-popup>
        <van-popup v-model:show="showDatePicker" position="bottom" round>
            <van-date-picker type="datetime" title="选择过期时间" @confirm="onDatePicked" @cancel="showDatePicker = false" />
        </van-popup>
    </div>
</template>

<script>
import { showConfirmDialog, showToast } from 'vant'
import {
    getAiPreferences,
    confirmAiPreference,
    deleteAiPreference,
    setAiPreferenceInjection
} from '@/api/px/life/aiPreference'

export default {
    name: 'MAiPreference',
    data() {
        return {
            preferences: [],
            allowedKeys: [],
            injectionEnabled: true,
            loading: false,
            saving: false,
            injectionSaving: false,
            showKeyPicker: false,
            showDatePicker: false,
            keyRef: '',
            keyRefLabel: '',
            form: { value: '', expiresAtText: '', expiresAt: null, revision: null }
        }
    },
    computed: {
        keyColumns() {
            return this.allowedKeys.map(item => ({ text: item.label, value: item.namespace + '|' + item.key }))
        }
    },
    mounted() {
        this.load()
    },
    methods: {
        async load() {
            this.loading = true
            try {
                const res = await getAiPreferences()
                this.preferences = res.data.list || []
                this.allowedKeys = res.data.allowedKeys || []
                this.injectionEnabled = !!res.data.injectionEnabled
            } catch (e) {
                showToast('偏好加载失败')
            } finally {
                this.loading = false
            }
        },
        onKeyPicked({ selectedOptions }) {
            const option = selectedOptions[0]
            if (option) {
                this.keyRef = option.value
                this.keyRefLabel = option.text
            }
            this.showKeyPicker = false
        },
        onDatePicked({ selectedValues }) {
            // van-date-picker datetime 返回 [yyyy, MM, dd, HH, mm]
            const [y, m, d, h, min] = selectedValues
            this.form.expiresAtText = `${y}-${m}-${d} ${h}:${min}:00`
            this.form.expiresAt = this.form.expiresAtText
            this.showDatePicker = false
        },
        openEdit(item) {
            this.keyRef = item.namespace + '|' + item.key
            this.keyRefLabel = item.label
            this.form = {
                value: item.value,
                expiresAtText: item.expiresAt || '',
                expiresAt: item.expiresAt || null,
                revision: item.revision
            }
        },
        async savePreference() {
            const [namespace, key] = (this.keyRef || '').split('|')
            if (!namespace || !this.form.value.trim()) {
                showToast('请选择类型并填写内容')
                return
            }
            this.saving = true
            try {
                await confirmAiPreference({
                    namespace,
                    key,
                    value: this.form.value.trim(),
                    expiresAt: this.form.expiresAt,
                    revision: this.form.revision
                })
                showToast('已保存')
                this.keyRef = ''
                this.keyRefLabel = ''
                this.form = { value: '', expiresAtText: '', expiresAt: null, revision: null }
                this.load()
            } catch (e) {
                showToast((e && e.message) || '保存失败')
            } finally {
                this.saving = false
            }
        },
        removePreference(item) {
            showConfirmDialog({ title: '删除偏好', message: `删除「${item.label}」后立即停止注入，且不会自动恢复。` })
                .then(async () => {
                    try {
                        await deleteAiPreference(item.namespace, item.key)
                        showToast('已删除')
                        this.load()
                    } catch (e) {
                        showToast('删除失败')
                    }
                }).catch(() => {})
        },
        async toggleInjection(enabled) {
            this.injectionSaving = true
            try {
                await setAiPreferenceInjection(enabled)
                showToast(enabled ? '已开启注入' : '已关闭注入，偏好保留')
            } catch (e) {
                this.injectionEnabled = !enabled
                showToast('操作失败')
            } finally {
                this.injectionSaving = false
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.ai-preference {
    padding-bottom: 24px;
}

.preference-card {
    margin: 12px 12px 0;
    padding: 12px;
}

.preference-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 14px;
}

.preference-tip {
    margin: 8px 0 0;
    font-size: 12px;
    color: var(--pnkx-text-secondary);
}

.preference-item {
    padding: 10px 0;
    border-bottom: 1px solid var(--pnkx-border);

    &:last-child {
        border-bottom: none;
    }

    &__head {
        display: flex;
        align-items: center;
        justify-content: space-between;
    }

    &__label {
        font-size: 14px;
        font-weight: 600;
    }

    &__value {
        margin-top: 4px;
        font-size: 13px;
        color: var(--pnkx-text);
    }

    &__meta {
        margin-top: 2px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }

    &__actions {
        display: flex;
        gap: 8px;
        margin-top: 8px;
    }
}

.preference-actions {
    padding: 12px 4px 0;
}
</style>

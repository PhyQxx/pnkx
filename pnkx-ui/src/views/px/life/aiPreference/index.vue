<template>
  <div class="ai-preference-page">
    <el-card shadow="never" class="panel-card">
      <template #header>
        <div class="card-header">
          <span>已记住的偏好</span>
          <div class="header-controls">
            <span class="injection-label">允许注入到 AI 回复</span>
            <el-switch v-model="injectionEnabled" :loading="injectionSaving" @change="toggleInjection" />
          </div>
        </div>
      </template>
      <el-alert
        class="privacy-tip"
        type="info"
        :closable="false"
        show-icon
        title="偏好只在你明确确认后保存；删除后立即停止注入，但不等于从历史聊天原文中移除，如需清除请配合清空会话。"
      />
      <el-empty v-if="!loading && preferences.length === 0" description="还没有已确认的偏好">
        <template #description>
          <span>从下方选择一个偏好类型并确认后，AI 会在对话与报告中参考它。</span>
        </template>
      </el-empty>
      <el-table v-else :data="preferences" v-loading="loading" style="width: 100%">
        <el-table-column prop="label" label="类型" width="140" />
        <el-table-column prop="value" label="内容" min-width="220" show-overflow-tooltip />
        <el-table-column prop="confirmedAt" label="确认时间" width="170" />
        <el-table-column label="有效期" width="130">
          <template #default="{ row }">{{ row.expiresAt || '长期' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" text type="danger" @click="removePreference(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="never" class="panel-card">
      <template #header><span>新增 / 修改偏好</span></template>
      <el-form label-position="top" :disabled="saving">
        <el-form-item label="偏好类型">
          <el-select v-model="form.keyRef" placeholder="选择偏好类型" style="width: 100%">
            <el-option v-for="item in allowedKeys" :key="item.namespace + '.' + item.key"
                       :label="item.label" :value="item.namespace + '|' + item.key" />
          </el-select>
        </el-form-item>
        <el-form-item label="内容（200 字以内）">
          <el-input v-model="form.value" maxlength="200" show-word-limit
                    placeholder="例如：不太能吃辣；今年想读完 12 本书" />
        </el-form-item>
        <el-form-item label="有效期（留空为长期）">
          <el-date-picker v-model="form.expiresAt" type="datetime" placeholder="选择过期时间"
                          value-format="YYYY-MM-DD HH:mm:ss" style="width: 100%" />
        </el-form-item>
        <div class="form-actions">
          <el-button :disabled="saving" @click="resetForm">清空</el-button>
          <el-button type="primary" :loading="saving" @click="savePreference">保存偏好</el-button>
        </div>
      </el-form>
    </el-card>
  </div>
</template>

<script>
import {
  getAiPreferences,
  confirmAiPreference,
  deleteAiPreference,
  setAiPreferenceInjection
} from '@/api/px/life/aiPreference'

export default {
  name: 'AiPreference',
  data() {
    return {
      preferences: [],
      allowedKeys: [],
      injectionEnabled: true,
      loading: false,
      saving: false,
      injectionSaving: false,
      form: { keyRef: '', value: '', expiresAt: null, revision: null }
    }
  },
  created() {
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
        this.$modal.msgError('偏好加载失败，请重试')
      } finally {
        this.loading = false
      }
    },
    openEdit(row) {
      this.form = {
        keyRef: row.namespace + '|' + row.key,
        value: row.value,
        expiresAt: row.expiresAt || null,
        revision: row.revision
      }
    },
    resetForm() {
      this.form = { keyRef: '', value: '', expiresAt: null, revision: null }
    },
    async savePreference() {
      const [namespace, key] = (this.form.keyRef || '').split('|')
      if (!namespace || !this.form.value.trim()) {
        this.$modal.msgWarning('请选择偏好类型并填写内容')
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
        this.$modal.msgSuccess('偏好已保存并生效')
        this.resetForm()
        this.load()
      } catch (e) {
        this.$modal.msgError((e && e.message) || '保存失败，请刷新后重试')
      } finally {
        this.saving = false
      }
    },
    async removePreference(row) {
      this.$modal.confirm(`删除后立即停止注入，且不会自动恢复。确定删除「${row.label}」？`).then(async () => {
        try {
          await deleteAiPreference(row.namespace, row.key)
          this.$modal.msgSuccess('已删除')
          this.load()
        } catch (e) {
          this.$modal.msgError('删除失败，请重试')
        }
      }).catch(() => {})
    },
    async toggleInjection(enabled) {
      this.injectionSaving = true
      try {
        await setAiPreferenceInjection(enabled)
        this.$modal.msgSuccess(enabled ? '已开启注入，对新请求生效' : '已关闭注入，已保存的偏好保留')
      } catch (e) {
        this.injectionEnabled = !enabled
        this.$modal.msgError('操作失败，请重试')
      } finally {
        this.injectionSaving = false
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.ai-preference-page {
  max-width: 900px;
  margin: 0 auto;
  padding: 20px;
}

.panel-card {
  margin-bottom: 18px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-controls {
  display: flex;
  align-items: center;
  gap: 8px;
}

.injection-label {
  font-size: 13px;
  color: var(--pnkx-text-secondary);
}

.privacy-tip {
  margin-bottom: 12px;
}

.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>

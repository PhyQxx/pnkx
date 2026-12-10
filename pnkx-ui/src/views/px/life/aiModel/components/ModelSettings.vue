<!--
 * @File: index
 * @Author: PHY
 * @Date: 2026/4/18
 * @Description: AI模型配置管理
-->
<template>
  <div class="ai-model-container">
    <!-- 主内容区 -->
    <div class="page-content">
      <div class="pnkx-page-toolbar">
        <el-button icon="Refresh" size="small" :loading="loading" @click="getList">刷新</el-button>
        <el-button type="primary" size="small" @click="openAdd">
          <el-icon><Plus /></el-icon> 新增模型
        </el-button>
      </div>

      <el-alert
        v-if="loadError"
        :title="loadError"
        type="error"
        show-icon
        :closable="false"
        class="pnkx-state-banner"
      >
        <template #default>
          <el-button size="small" type="primary" plain @click="getList">重试加载</el-button>
        </template>
      </el-alert>

      <!-- 默认模型提示 -->
      <div v-if="defaultModel" class="default-tip">
        <el-tag type="success" size="default">默认启用</el-tag>
        <span class="default-name">{{ defaultModel.modelName }}</span>
        <span class="default-key">{{ defaultModel.modelKey }}</span>
        <span class="default-url">{{ defaultModel.baseUrl }}</span>
      </div>

      <el-alert
        title="默认模型失败、超时或无响应内容时，自动尝试其他已启用模型。备用顺序越小越优先，相同时优先新增的模型；流式回答开始输出后不再切换。"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
      />

      <!-- 模型列表 -->
      <div v-if="list.length > 0" v-loading="loading" class="model-grid">
        <div
          v-for="item in list"
          :key="item.id"
          class="model-card"
          :class="{ 'is-default': item.isDefault === '1' || item.isDefault === 1 }"
        >
          <div class="card-header">
            <div class="card-info">
              <div class="model-name">{{ item.modelName || item.name }}</div>
              <div class="model-key">{{ item.modelKey || item.provider || '-' }}</div>
            </div>
            <div class="card-tags">
              <el-tag v-if="item.isDefault === '1' || item.isDefault === 1" type="success" size="small">默认</el-tag>
              <el-tag v-if="item.isEnabled === '0'" type="warning" size="small" effect="plain">已禁用</el-tag>
              <el-tag v-if="capabilityStatus[item.id] === 'verified'" type="success" size="small" effect="plain">结构化已验证</el-tag>
              <el-tag v-else-if="capabilityStatus[item.id] === 'failed'" type="danger" size="small" effect="plain">结构化验证失败</el-tag>
            </div>
          </div>
          <div class="card-url">{{ item.baseUrl }}</div>
          <div class="card-secret">
            <span class="card-secret__label">API Key：</span>
            <span class="card-secret__val">{{ maskApiKey(item.apiKey) }}</span>
          </div>
          <div class="card-url">备用顺序：{{ item.sort ?? 0 }}</div>
          <div class="card-footer">
            <el-button size="small" text :loading="probing === item.id" @click="handleProbe(item)">验证结构化</el-button>
            <el-button size="small" plain @click="handleEdit(item)">编辑</el-button>
            <el-button
              v-if="item.isDefault !== '1' && item.isDefault !== 1"
              size="small"
              type="primary"
              @click="handleSetDefault(item)"
            >设为默认</el-button>
            <el-button size="small" type="danger" plain @click="handleDelete(item)">删除</el-button>
          </div>
        </div>
      </div>

      <el-empty v-else-if="!loading" description="暂无配置，点击右上角新增" />
    </div>

    <!-- 新增/编辑弹窗 -->
    <el-dialog
      :title="isEdit ? '编辑模型' : '新增模型'"
      v-model="showDialog"
      width="520px"
      :close-on-click-modal="false"
      custom-class="ai-model-dialog"
    >
      <el-form
        ref="form"
        :model="form"
        :rules="formRules"
        label-position="top"
      >
        <el-form-item label="模型名称" prop="modelName">
          <el-input v-model="form.modelName" placeholder="如：DeepSeek" />
        </el-form-item>
        <el-form-item label="模型标识" prop="modelKey">
          <el-input v-model="form.modelKey" placeholder="如：deepseek-chat" />
        </el-form-item>
        <el-form-item label="API地址" prop="baseUrl">
          <el-input v-model="form.baseUrl" placeholder="如：https://api.deepseek.com" />
        </el-form-item>
        <el-form-item label="API Key" :prop="isEdit ? '' : 'apiKey'">
          <el-input v-model="form.apiKey" type="password" :placeholder="isEdit ? '留空则不修改' : '请输入API Key'" show-password />
        </el-form-item>
        <el-form-item label="温度参数" prop="temperature">
          <el-input-number
            v-model="form.temperature"
            :min="0"
            :max="2"
            :step="0.1"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备用顺序（越小越优先）">
          <el-input-number v-model="form.sort" :min="0" :max="2147483647" :precision="0" />
        </el-form-item>
        <el-form-item label="设为默认">
          <el-switch v-model="isDefaultChecked" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="isEnabledChecked" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="isEdit" :loading="testing" @click="handleTest">测试</el-button>
        <el-button @click="showDialog = false">取消</el-button>
        <el-button type="primary" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import {
  listAiModel,
  addAiModel,
  updateAiModel,
  delAiModel,
  setDefaultAiModel,
  testAiModel
} from '@/api/px/life/aiModel'
import { getAiModelCapability, probeAiModelCapability } from '@/api/px/life/aiCapabilityProbe'

export default {
  name: 'AiModelSettings',
  data() {
    return {
      loading: false,
      loadError: '',
      list: [],
      defaultModel: null,
      showDialog: false,
      isEdit: false,
      testing: false,
      probing: null,
      capabilityStatus: {},
      isDefaultChecked: false,
      isEnabledChecked: true,
      form: {
        id: null,
        modelName: '',
        modelKey: '',
        baseUrl: '',
        apiKey: '',
        temperature: 0.7,
        sort: 0
      },
      formRules: {
        modelName: [{ required: true, message: '请输入模型名称', trigger: 'blur' }],
        modelKey: [{ required: true, message: '请输入模型标识', trigger: 'blur' }],
        baseUrl: [{ required: true, message: '请输入API地址', trigger: 'blur' }],
        apiKey: [{ required: true, message: '请输入API Key', trigger: 'blur' }]
      }
    }
  },
  mounted() {
    this.getList()
  },
  methods: {
    maskApiKey(val) {
      if (!val) return '已安全存储（不回显）'
      const s = String(val)
      if (s.includes('*') || s.includes('•')) return s
      if (s.length <= 8) return '••••••••'
      return `${s.slice(0, 4)}••••••${s.slice(-4)}`
    },
    getList() {
      this.loading = true
      this.loadError = ''
      listAiModel().then(res => {
        this.list = res.rows || res.data || []
        this.defaultModel = this.list.find(i => i.isDefault === '1' || i.isDefault === 1) || null
        this.loading = false
        this.loadCapabilities()
      }).catch(() => {
        this.loading = false
        this.loadError = 'AI 模型列表加载失败，请稍后重试'
      })
    },
    loadCapabilities() {
      this.list.forEach(item => {
        getAiModelCapability(item.id).then(res => {
          const rows = res.data || []
          const verified = rows.find(r => r.status === 'verified')
          const failed = rows.find(r => r.status === 'failed')
          if (verified) this.capabilityStatus[item.id] = 'verified'
          else if (failed) this.capabilityStatus[item.id] = 'failed'
        }).catch(() => {})
      })
    },
    handleProbe(item) {
      this.probing = item.id
      probeAiModelCapability(item.id).then(res => {
        if (res.data.status === 'verified') {
          this.$notify.success(`「${item.modelName}」结构化输出验证通过`)
        } else {
          this.$notify.warning(`「${item.modelName}」结构化输出验证失败：${res.data.errorCode || '未知原因'}`)
        }
        this.loadCapabilities()
      }).catch(e => {
        this.$notify.error((e && e.message) || '探测失败，请稍后重试')
      }).finally(() => {
        this.probing = null
      })
    },
    openAdd() {
      this.isEdit = false
      this.form = {
        id: null,
        modelName: '',
        modelKey: '',
        baseUrl: '',
        apiKey: '',
        temperature: 0.7,
        sort: 0
      }
      this.isDefaultChecked = false
      this.isEnabledChecked = true
      this.showDialog = true
    },
    handleEdit(item) {
      this.isEdit = true
      this.form = {
        id: item.id,
        modelName: item.modelName,
        modelKey: item.modelKey,
        baseUrl: item.baseUrl,
        apiKey: '',
        temperature: item.temperature,
        sort: item.sort ?? 0
      }
      this.isDefaultChecked = item.isDefault === '1'
      this.isEnabledChecked = item.isEnabled === '1'
      this.showDialog = true
    },
    handleSubmit() {
      this.$refs.form.validate(valid => {
        if (!valid) return
        const data = {
          ...this.form,
          isDefault: this.isDefaultChecked ? '1' : '0',
          isEnabled: this.isEnabledChecked ? '1' : '0'
        }
        // 编辑时未填写apiKey则不传，避免用脱敏值覆盖真实密钥
        if (this.isEdit && !data.apiKey) {
          delete data.apiKey
        }
        const action = this.isEdit ? updateAiModel(data) : addAiModel(data)
        action.then(res => {
          this.$notify.success(this.isEdit ? '修改成功' : '新增成功')
          this.showDialog = false
          this.getList()
        })
      })
    },
    handleTest() {
      this.$refs.form.validate(valid => {
        if (!valid) return
        const data = { ...this.form }
        if (!data.apiKey) {
          delete data.apiKey
        }
        this.testing = true
        testAiModel(data).then(res => {
          const duration = res.data == null ? '' : `（${res.data}ms）`
          this.$notify.success(`连接测试成功${duration}`)
        }).finally(() => {
          this.testing = false
        })
      })
    },
    handleSetDefault(item) {
      this.$confirm(`确认将「${item.modelName}」设为默认模型？`, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消'
      }).then(() => {
        setDefaultAiModel(item.id).then(res => {
          this.$notify.success('设置成功')
          this.getList()
        })
      }).catch(() => {})
    },
    handleDelete(item) {
      this.$confirm(`确认删除「${item.modelName}」？`, '警告', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        delAiModel(item.id).then(res => {
          this.$notify.success('删除成功')
          this.getList()
        })
      }).catch(() => {})
    }
  }
}
</script>

<style lang="scss" scoped>
.ai-model-container {
  padding: 0;
  min-height: 0;
  background: var(--pnkx-bg);
}

.page-content {
  padding: 16px 0;
}

.default-tip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding: 12px 16px;
  background: var(--pnkx-surface);
  border-radius: var(--pnkx-radius-lg);
  margin-bottom: var(--space-4);
  border: 1px solid var(--pnkx-border);
  border-left: 4px solid var(--pnkx-primary);

  .default-name {
    font-size: var(--text-sm);
    font-weight: var(--font-semibold);
    color: var(--pnkx-primary);
  }

  .default-key {
    font-size: var(--text-xs);
    color: var(--pnkx-text-secondary);
  }

  .default-url {
    font-size: var(--text-xs);
    color: var(--pnkx-text-muted);
    flex: 1;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.model-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(310px, 1fr));
  gap: var(--space-4);
}

.model-card {
  background: var(--pnkx-surface);
  border-radius: var(--pnkx-radius-lg);
  padding: var(--space-4) var(--space-5);
  box-shadow: var(--pnkx-shadow-sm);
  border: 1px solid var(--pnkx-border);
  transition: border-color var(--duration-normal) var(--ease-default), box-shadow var(--duration-normal) var(--ease-default);

  &.is-default {
    border-color: var(--pnkx-primary);
    border-left-width: 4px;
  }

  &:hover {
    box-shadow: var(--pnkx-shadow-md);
  }

  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: flex-start;
    margin-bottom: var(--space-3);

    .model-name {
      font-size: var(--text-base);
      font-weight: var(--font-semibold);
      color: var(--pnkx-text);
    }

    .model-key {
      font-size: var(--text-xs);
      color: var(--pnkx-text-secondary);
      margin-top: var(--space-1);
    }

    .card-tags {
      display: flex;
      gap: var(--space-2);
    }
  }

  .card-url {
    font-size: var(--text-xs);
    color: var(--pnkx-text-secondary);
    margin-bottom: var(--space-2);
    word-break: break-all;
  }

  .card-secret {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: var(--text-xs);
    margin-bottom: var(--space-2);
    color: var(--pnkx-text-secondary);

    &__val {
      font-family: var(--font-mono, monospace);
      padding: 1px 6px;
      border-radius: 4px;
      background: var(--pnkx-surface-muted);
      color: var(--pnkx-text);
    }
  }

  .card-footer {
    display: flex;
    gap: var(--space-2);
    justify-content: flex-end;
    margin-top: var(--space-3);
  }
}

.ai-model-dialog {
  .el-input-number {
    width: 100%;
  }
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: var(--space-3);
}
</style>

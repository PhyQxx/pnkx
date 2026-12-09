<template>
  <div class="ai-config-page">
    <h2>AI 配置</h2>
    <el-tabs v-model="activeTab">
      <el-tab-pane label="模型配置" name="models"><ModelSettings /></el-tab-pane>
      <el-tab-pane label="功能配置" name="features" lazy>
        <FeatureSettings v-if="canManageFeatures" />
        <el-empty v-else description="仅系统参数管理员可管理全局 AI 功能配置" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script>
import ModelSettings from './components/ModelSettings.vue'
import FeatureSettings from './components/FeatureSettings.vue'
export default {
  name: 'AiModel',
  components: { ModelSettings, FeatureSettings },
  data: () => ({ activeTab: 'models' }),
  computed: {
    canManageFeatures() {
      const permissions = this.$store.getters.permissions || []
      return permissions.includes('*:*:*') || permissions.includes('system:config:edit')
    }
  }
}
</script>

<style scoped>
.ai-config-page { padding: 16px 20px; }
h2 { margin: 0 0 16px; font-size: var(--text-lg, 18px); color: var(--pnkx-text); }
@media (max-width: 767px) { .ai-config-page { padding: 12px; } }
</style>

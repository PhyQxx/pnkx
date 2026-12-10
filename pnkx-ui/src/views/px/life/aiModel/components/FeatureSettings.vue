<template>
  <div v-loading="loading" class="feature-settings">
    <el-alert v-if="error" class="feature-error" type="error" :closable="false" show-icon :title="error">
      <template #default><el-button size="small" @click="load">重新加载</el-button></template>
    </el-alert>
    <el-form v-if="form" label-position="top" :disabled="loading || saving" class="feature-form">
      <div class="feature-grid">
        <div v-for="item in switches" :key="item.key" class="feature-card">
          <div class="feature-card-heading"><span>{{ item.title }}</span><el-switch v-model="form[item.key]" :aria-label="item.title" /></div>
          <p>{{ item.description }}</p>
        </div>
      </div>
      <div class="feature-grid">
        <div v-for="domain in domains" :key="domain.key" class="feature-card">
          <div class="feature-card-heading"><span>{{ domain.title }}</span></div>
          <p>{{ domain.description }}</p>
          <div class="domain-controls">
            <label v-if="domain.query">查询 <el-switch :model-value="domainOn('extendedQueries', domain.key)" :aria-label="domain.title + '查询'" @update:model-value="value => setDomain('extendedQueries', domain.key, value)" /></label>
            <label v-if="domain.plan">草稿 <el-switch :model-value="domainOn('extendedPlanning', domain.key)" :aria-label="domain.title + '草稿'" @update:model-value="value => setDomain('extendedPlanning', domain.key, value)" /></label>
          </div>
        </div>
      </div>
      <el-form-item label="开放用户">
        <el-input v-model="form.userIds" maxlength="64" placeholder="* 表示所有登录用户；或填写用户编号，用英文逗号分隔" />
        <span class="field-help">留空表示暂不向任何用户开放，不能绕过原有业务数据权限。</span>
      </el-form-item>
      <el-form-item label="允许使用 Agent 的模型">
        <el-select v-model="selectedModels" multiple placeholder="选择已验证工具调用能力的启用模型" style="width:100%">
          <el-option v-for="model in modelOptions" :key="model.id" :label="model.label" :value="model.id" :disabled="model.disabled" />
        </el-select>
        <span class="field-help">模型必须先启用并验证工具调用能力。选择模型不会修改它的默认状态、密钥或生成参数。</span>
      </el-form-item>
      <el-collapse>
        <el-collapse-item title="调用与上下文限制" name="limits">
          <div class="limit-grid">
            <el-form-item label="模型最大轮数"><el-input-number v-model="form.maxIters" :min="1" :max="6" :precision="0" /></el-form-item>
            <el-form-item label="单次请求读取工具上限"><el-input-number v-model="form.maxToolCalls" :min="1" :max="16" :precision="0" /></el-form-item>
            <el-form-item label="上下文字符阈值"><el-input-number v-model="form.maxContextChars" :min="8000" :max="200000" :step="1000" :precision="0" /></el-form-item>
            <el-form-item label="上下文消息阈值"><el-input-number v-model="form.maxContextMessages" :min="8" :max="256" :precision="0" /></el-form-item>
            <el-form-item label="压缩时优先保留轮数"><el-input-number v-model="form.keepTurns" :min="1" :max="20" :precision="0" /></el-form-item>
          </div>
        </el-collapse-item>
      </el-collapse>
      <div class="feature-actions">
        <el-button @click="load">重新加载</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存功能配置</el-button>
      </div>
    </el-form>

    <!-- 扩展能力（新路径）：独立参数 ai.agent.capabilities，独立 revision 校验；默认全部关闭 -->
    <el-divider content-position="left"><span class="capabilities-divider">扩展能力（默认关闭，逐步开放）</span></el-divider>
    <el-form v-if="caps" label-position="top" :disabled="loading || capsSaving" class="feature-form">
      <div class="feature-grid">
        <div v-for="item in capabilitySwitches" :key="item.key" class="feature-card">
          <div class="feature-card-heading"><span>{{ item.title }}</span><el-switch v-model="caps[item.key]" :aria-label="item.title" /></div>
          <p>{{ item.description }}</p>
        </div>
      </div>
      <el-form-item label="扩展能力开放用户">
        <el-input v-model="caps.userIds" maxlength="64" placeholder="* 表示名单内全量用户；或填写用户编号，用英文逗号分隔" />
        <span class="field-help">新能力名单只能收窄原查询 Agent 权限，不能扩大；留空表示不向任何用户开放。</span>
      </el-form-item>
      <div class="feature-actions">
        <el-button @click="loadCaps">重新加载</el-button>
        <el-button type="primary" :loading="capsSaving" @click="saveCaps">保存扩展能力</el-button>
      </div>
    </el-form>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getAiFeatures, saveAiFeatures } from '@/api/px/life/aiFeatures'
import { getAiCapabilities, saveAiCapabilities } from '@/api/px/life/aiCapabilities'
import { listAiModel } from '@/api/px/life/aiModel'

const form = ref(null), models = ref([]), error = ref(''), loading = ref(false), saving = ref(false)
const caps = ref(null), capsError = ref(''), capsSaving = ref(false)
const switches = [
  { key: 'readOnlyEnabled', title: '查询 Agent', description: '开放通过真实业务工具进行查询和分析；用户与模型名单共同生效。关闭后使用原有处理流程。' },
  { key: 'planningEnabled', title: '多步骤草稿', description: '准备和修订待办、笔记、日记等支持的操作草稿。执行业务操作仍需用户确认，并要求查询 Agent 已开启。' },
  { key: 'conversationEnabled', title: '服务端多轮会话', description: '为 Agent 保存工具上下文、请求回执和摘要。关闭后保留展示历史及既有计划，不会自动删除数据。' },
  { key: 'supplyQueriesEnabled', title: '采购、库存与餐饮查询', description: '开放采购清单、有效库存、菜谱和餐饮计划四个只读工具，要求查询 Agent 已开启，不会自动结算或扣减库存。' },
  { key: 'supplyPlanningEnabled', title: '采购与餐饮草稿', description: '准备向已有清单添加商品和安排餐饮的操作草稿，确认后才写入。要求查询 Agent、多步骤草稿及采购餐饮查询均开启；不自动结算或扣减库存。' },
  { key: 'financeQueriesEnabled', title: '财务只读查询', description: '开放本人账单明细、完整收支汇总、分类账户候选和疑似重复查询。要求查询 Agent 已开启，不会新增、修改或删除账单。关闭后仍可使用原有账单分析。' }
]
const capabilitySwitches = [
  { key: 'reportEnabled', title: '统一报告生成', description: '生活报告页面、聊天与订阅任务共用同一生成链路：精确统计、来源引用与运行状态。仍要求查询 Agent 及其名单先满足。' },
  { key: 'analysisEnabled', title: '专题分析', description: '记账与日记页面专题分析改走统一查询服务，统计口径与报告一致。' },
  { key: 'structuredEnabled', title: '结构化输出', description: '意图识别与记账解析使用受控 Schema 输出；关闭后回退原解析器，不改变页面功能。' }
]
const domains = [
  { key: 'reminder', title: '提醒与纪念日', query: true, plan: true, description: '查询本人提醒、纪念日与礼物，准备对应操作草稿。' },
  { key: 'reading', title: '阅读与内容整理', query: true, plan: true, description: '查询本人书籍、章节、摘录及收藏网页，准备阅读与内容整理草稿。' },
  { key: 'finance', title: '财务操作', plan: true, description: '准备记账、账单变更与预算草稿；查询沿用财务只读开关。' },
  { key: 'inventory', title: '库存操作', plan: true, description: '准备入库、取用及盘点草稿；查询沿用采购库存查询开关。' },
  { key: 'supply', title: '采购编排', plan: true, description: '准备采购生成与商品状态草稿；来源变化须重新预览，不自动结算。' },
  { key: 'medicine', title: '药箱库存与效期', query: true, description: '仅在主动询问药箱时查询本人名称、数量与效期，不发送用药备注。' },
  { key: 'assignment', title: '事项分工', query: true, plan: true, description: '按当前空间资格查询候选并准备转派草稿。' },
  { key: 'export', title: '个人数据导出', plan: true, description: '仅创建待确认申请；导出文件需登录鉴权下载，不发送整份数据给模型。' }
]
function domainOn(field, key) { return (form.value?.[field] || '').split(',').includes(key) }
function setDomain(field, key, value) {
  const keys = new Set((form.value[field] || '').split(',').filter(Boolean))
  if (value) keys.add(key); else keys.delete(key)
  form.value[field] = [...keys].sort().join(',')
}
const selectedModels = computed({
  get: () => form.value?.modelIds ? form.value.modelIds.split(',').filter(Boolean) : [],
  set: value => { form.value.modelIds = value.join(',') }
})
const modelOptions = computed(() => {
  const options = models.value.map(model => ({ id: String(model.id), label: `${model.modelName}（${model.modelKey}）`, disabled: String(model.isEnabled) !== '1' }))
  for (const id of selectedModels.value) if (!options.some(model => model.id === id)) options.push({ id, label: `模型 #${id}（当前不可用）`, disabled: true })
  return options
})
async function load() {
  if (saving.value || loading.value) return
  loading.value = true
  error.value = ''
  try {
    const [features, list] = await Promise.all([getAiFeatures(), listAiModel({ pageNum: 1, pageSize: 500 })])
    form.value = { ...features.data }
    models.value = list.rows || list.data || []
  } catch { error.value = '功能配置加载失败，请重新加载；尚未保存的内容会保留。' }
  finally { loading.value = false }
}
async function save() {
  if (!form.value || saving.value || loading.value) return
  saving.value = true
  error.value = ''
  try {
    const result = await saveAiFeatures({ ...form.value })
    form.value = { ...result.data }
    ElMessage.success('AI 功能配置已保存，新请求立即生效')
  } catch { error.value = '保存失败，当前填写内容已保留。若配置已被其他人修改，请重新加载后再保存。' }
  finally { saving.value = false }
}
async function loadCaps() {
  if (capsSaving.value) return
  capsError.value = ''
  try {
    const result = await getAiCapabilities()
    caps.value = { ...result.data }
  } catch { caps.value = null }
}
async function saveCaps() {
  if (!caps.value || capsSaving.value) return
  capsSaving.value = true
  capsError.value = ''
  try {
    const result = await saveAiCapabilities({ ...caps.value })
    caps.value = { ...result.data }
    ElMessage.success('扩展能力已保存，新请求立即生效')
  } catch { capsError.value = '扩展能力保存失败，当前填写内容已保留。若配置已被其他人修改，请重新加载后再保存。' }
  finally { capsSaving.value = false }
}
onMounted(() => { load(); loadCaps() })
</script>

<style scoped>
.feature-settings { max-width: 1080px; padding: 4px 0 20px; }
.feature-error, .feature-form { margin-top: 16px; }
.feature-grid, .limit-grid { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 16px; margin-bottom: 20px; }
.feature-card { padding: 16px; border: 1px solid var(--pnkx-border); border-radius: var(--pnkx-radius-lg,12px); background: var(--pnkx-surface); }
.feature-card-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; font-size: 14px; font-weight: 600; }
.feature-card-heading > span { font-size: inherit; }
.feature-card p, .field-help { color: var(--pnkx-text-secondary); font-size: 13px; line-height: 1.6; }
.domain-controls { display: flex; gap: 24px; }
.domain-controls label { display: flex; align-items: center; gap: 8px; font-size: 13px; }
.feature-card p { margin: 8px 0 0; }
.field-help { display: block; margin-top: 6px; }
.feature-actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 20px; }
.capabilities-divider { color: var(--pnkx-text-secondary); font-size: 13px; }
@media (max-width: 767px) { .feature-grid, .limit-grid { grid-template-columns: 1fr; } }
</style>

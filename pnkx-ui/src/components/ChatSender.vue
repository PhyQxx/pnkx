<template>
  <div class="chat-sender">
    <XSender ref="sender" :device="mobile ? 'h5' : 'pc'" :loading="loading" :disabled="disabled"
      :clearable="false" :auto-focus="false" :max-length="12000" placeholder="输入消息…" :submit-type="mobile ? 'shiftEnter' : 'enter'"
      @change="syncText" @submit="submit" @cancel="$emit('stop')">
      <template #action-list>
        <button v-if="loading" type="button" class="sender-button" aria-label="停止生成" @click="$emit('stop')">停止</button>
        <button v-else type="button" class="sender-button" aria-label="发送消息" :disabled="disabled || !modelValue.trim()" @click="submit">发送</button>
      </template>
    </XSender>
    <div class="sender-tools">
      <el-select v-model="selectedModel" aria-label="选择模型" placeholder="默认模型" size="small" clearable :disabled="loading || disabled" style="width: 130px">
        <el-option v-for="model in models" :key="model.id" :label="model.modelName" :value="model.id" />
      </el-select>
      <el-switch v-model="thinking" aria-label="深度思考" inline-prompt active-text="深度思考" inactive-text="快速回答" :disabled="loading || disabled" />
      <slot /><span>{{ mobile ? '可换行输入' : 'Enter 发送 · Shift+Enter 换行' }}</span></div>
  </div>
</template>
<script setup>
import { ref, watch, nextTick, onMounted } from 'vue'
import { XSender } from 'vue-element-plus-x'
import { listModels } from '@/api/px/ai/chat'
const props = defineProps({ modelValue: { type: String, default: '' }, loading: Boolean, disabled: Boolean, mobile: Boolean })
const emit = defineEmits(['update:modelValue', 'send', 'stop'])
const sender = ref(null)
const models = ref([])
const selectedModel = ref(null)
const thinking = ref(null)
onMounted(async () => {
  try {
    const res = await listModels()
    models.value = Array.isArray(res.data) ? res.data : Array.isArray(res.rows) ? res.rows : []
    // Do not overwrite a user's selection made while models were loading.
    if (selectedModel.value == null) selectedModel.value = models.value.find(m => m.isDefault === '1')?.id || null
  } catch { /* the server default remains available */ }
})
let replacing = null
function syncText() {
  const text = sender.value?.getModelValue()?.text || ''
  if (replacing !== null && text !== replacing) return
  replacing = null
  emit('update:modelValue', text)
}
function submit() { syncText(); if (!props.loading && !props.disabled) emit('send', { modelId: selectedModel.value || null, thinking: thinking.value }) }
watch(() => props.modelValue, async text => {
  await nextTick()
  if ((sender.value?.getModelValue()?.text || '') !== text) {
    replacing = text
    await sender.value?.getSender()?.reset({ chatNode: text.split('\n').map(line => [{ type: 'Write', text: line }]) })
    syncText()
  }
}, { immediate: true })
</script>
<style scoped>
.chat-sender { width: 100%; min-width: 0; }
.sender-button { font-size: 14px; font-weight: 500; min-width: 48px; min-height: 44px; border-radius: 8px; border: 1px solid var(--pnkx-border); background: var(--pnkx-primary); color: var(--pnkx-text-inverse); cursor: pointer; }
.sender-button:disabled { opacity: .45; cursor: default; }
.sender-tools { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; padding-top: 6px; font-size: 12px; color: var(--pnkx-text-muted); }
.sender-tools > span { margin-left: auto; font-size: 11px; }
.chat-sender :deep(.x-sender) { max-width: 100%; }
@media (max-width: 767px) { .chat-sender :deep([contenteditable]) { font-size: 16px; max-height: 120px; overflow-y: auto; } }
</style>

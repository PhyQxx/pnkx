<template>
  <div>
  <el-select aria-label="关联本人库存" :model-value="modelValue == null ? null : String(modelValue)" filterable remote clearable placeholder="关联本人库存（可不选）" :remote-method="search" :loading="loading" style="width:100%" @visible-change="value => value && search('')" @update:model-value="value => $emit('update:modelValue', value || null)">
    <el-option v-for="item in options" :key="item.id" :label="item.unavailable ? item.name : `${item.name} · ${item.current_stock} ${item.unit || ''}`" :value="String(item.id)" :disabled="item.unavailable" />
  </el-select>
  <p v-if="error" role="alert">{{ error }} <el-button link @click="search()">重试</el-button></p>
  </div>
</template>
<script setup>
import { onMounted, ref, watch } from 'vue'
import request from '@/utils/request'
const props = defineProps({ modelValue: [Number, String] })
defineEmits(['update:modelValue'])
const options = ref([]), loading = ref(false), error = ref('')
let generation = 0
async function search(keyword = '', id = '') {
  const turn = ++generation; loading.value = true; error.value = ''
  try {
    const result = await request({ url: '/agent-business/inventory-options', params: { keyword, id } })
    if (turn === generation) {
      options.value = result.data?.items || []
      if (id && !options.value.length) options.value = [{ id, name: `原关联 #${id}（已不可用，请清除）`, unavailable: true }]
    }
  } catch { if (turn === generation) error.value = '库存候选加载失败，已选关联保留。' }
  finally { if (turn === generation) loading.value = false }
}
watch(() => props.modelValue, value => { if (value && !options.value.some(item => String(item.id) === String(value))) search('', String(value)) })
onMounted(() => { if (props.modelValue) search('', String(props.modelValue)) })
</script>

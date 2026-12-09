<template>
  <div v-if="result?.sourceType === 'personal_export'">
    <el-button type="primary" plain :loading="busy" @click="download">下载个人导出（{{ result.recordCount }} 条）</el-button>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>
<script setup>
import { ref } from 'vue'
import { saveAs } from 'file-saver'
import request from '@/utils/request'
const props = defineProps({ result: Object })
const busy = ref(false), error = ref('')
async function download() {
  if (busy.value) return
  busy.value = true; error.value = ''
  try {
    const id = props.result?.sourceId, format = props.result?.format
    if (!id || !['json', 'csv'].includes(format)) throw new Error('导出结果不可用')
    const blob = await request({ url: `/personalExports/${encodeURIComponent(id)}/download`, responseType: 'blob' })
    if (!(blob instanceof Blob)) throw new Error('下载响应无效，请重试')
    if (blob.size < 8192 && blob.type.includes('json')) {
      const body = JSON.parse(await blob.text())
      if (body.code && body.code !== 200) throw new Error(body.msg || '导出已过期或权限已变化，请重新申请')
    }
    saveAs(blob, `个人数据导出.${format}`)
  } catch (failure) { error.value = failure?.message || '下载失败，请重试' }
  finally { busy.value = false }
}
</script>

<template>
  <div class="public-share-shell">
    <div class="public-share">
      <SharedNotes v-if="token" :key="token" :token="token" />
      <div v-else class="public-share-invalid">
        <el-empty description="分享链接无效或缺少访问凭证" />
      </div>
    </div>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import SharedNotes from './components/SharedNotes.vue'
const route = useRoute()
const token = computed(() => typeof route.query.token === 'string' ? route.query.token : '')
</script>
<style scoped>
.public-share-shell {
  min-height: 100vh;
  padding: 24px 16px;
  box-sizing: border-box;
  background: var(--pnkx-bg);
  color: var(--pnkx-text);
}

.public-share {
  max-width: 880px;
  margin: 0 auto;
  min-height: calc(100vh - 48px);
  background: var(--pnkx-surface);
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg, 12px);
  box-shadow: var(--pnkx-shadow-1);
  overflow: hidden;
}

.public-share-invalid {
  padding: 64px 20px;
}

@media (max-width: 640px) {
  .public-share-shell {
    padding: 12px;
  }

  .public-share {
    min-height: calc(100vh - 24px);
  }
}
</style>

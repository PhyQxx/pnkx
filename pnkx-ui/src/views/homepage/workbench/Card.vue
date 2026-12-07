<template>
    <section class="wb-card" :aria-labelledby="'workbench-' + card" :aria-busy="state.loading" :data-card="card">
        <header class="wb-card-heading">
            <h2 :id="'workbench-' + card" tabindex="-1">
                <span class="wb-card-icon" aria-hidden="true"><el-icon><component :is="icon" /></el-icon></span>
                {{ title }}
            </h2>
            <div v-if="!state.denied" class="wb-card-actions">
                <slot name="actions" />
                <button v-if="state.data !== null && !state.error" type="button" class="wb-refresh"
                    :aria-label="'刷新' + title" :disabled="state.loading" @click="$emit('retry')">
                    <el-icon aria-hidden="true"><Refresh /></el-icon>
                </button>
            </div>
        </header>
        <div v-if="state.denied" class="wb-status" role="status">当前账号无查看权限</div>
        <template v-else>
            <div v-if="state.error" class="wb-error" role="status">
                <div>
                    <strong>加载失败</strong>
                    <span v-if="state.updated">，上次更新 {{ state.updated }}</span>
                </div>
                <button type="button" class="wb-control" :disabled="state.loading" @click="$emit('retry')">重试</button>
            </div>
            <div v-if="state.data === null && state.loading" class="wb-placeholder" role="status">
                <span class="wb-sr-only">正在加载{{ title }}</span>
                <el-skeleton :rows="3" animated aria-hidden="true" />
            </div>
            <slot v-else-if="state.data !== null" />
        </template>
    </section>
</template>

<script setup>
import { Refresh } from '@element-plus/icons-vue'

defineProps({
    card: { type: String, required: true },
    title: { type: String, required: true },
    icon: { type: Object, required: true },
    state: { type: Object, required: true }
})
defineEmits(['retry'])
</script>

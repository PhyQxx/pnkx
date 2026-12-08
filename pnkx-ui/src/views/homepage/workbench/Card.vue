<template>
    <section class="wb-card" :aria-labelledby="'workbench-' + card" :aria-busy="state.loading" :data-card="card">
        <header class="wb-card-heading">
            <h2 :id="'workbench-' + card" tabindex="-1">
                <span class="wb-card-icon" aria-hidden="true"><el-icon><component :is="icon" /></el-icon></span>
                <span class="wb-card-title-text">{{ title }}</span>
            </h2>
            <div v-if="!state.denied" class="wb-card-actions">
                <slot name="actions" />
                <button v-if="state.error" type="button" class="wb-control wb-control--sm" :disabled="state.loading" @click="$emit('retry')">重试</button>
                <button v-else-if="state.data !== null" type="button" class="wb-refresh"
                    :aria-label="'刷新' + title" :disabled="state.loading" @click="$emit('retry')">
                    <el-icon aria-hidden="true"><Refresh /></el-icon>
                </button>
            </div>
        </header>

        <div class="wb-card-main">
            <div v-if="state.denied" class="wb-status" role="status">当前账号无查看权限</div>
            <template v-else>
                <div v-if="state.error" class="wb-error" role="status">
                    <div class="wb-error-copy">
                        <strong>加载失败</strong>
                        <span v-if="state.updated">，上次更新 {{ state.updated }}</span>
                    </div>
                </div>

                <div v-if="state.data === null && state.loading" class="wb-placeholder" role="status">
                    <span class="wb-sr-only">正在加载{{ title }}</span>
                    <el-skeleton :rows="3" animated aria-hidden="true" />
                </div>

                <template v-else-if="state.data !== null">
                    <div v-if="$slots.fixed" class="wb-card-fixed">
                        <slot name="fixed" />
                    </div>
                    <div class="wb-card-scroll-wrap" :class="{ 'has-top-fade': scrolledTop, 'has-bottom-fade': canScrollDown }">
                        <div
                            ref="scrollEl"
                            class="wb-card-scroll"
                            :data-wb-scroll="card"
                            :tabindex="(canScrollDown || scrolledTop) ? 0 : undefined"
                            role="region"
                            :aria-label="title + '内容'"
                            @scroll="syncScroll"
                            @focusin="onFocusIn"
                        >
                            <slot />
                        </div>
                    </div>
                </template>
            </template>
        </div>

        <footer v-if="$slots.footer && !state.denied && (state.data !== null || state.error)" class="wb-card-footer">
            <div class="wb-card-footer-main">
                <slot name="footer" />
            </div>
            <span v-if="canScrollDown" class="wb-scroll-hint" aria-hidden="true">↓ 滚动查看更多</span>
        </footer>
    </section>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, onUpdated, ref, watch } from 'vue'
import { Refresh } from '@element-plus/icons-vue'

const props = defineProps({
    card: { type: String, required: true },
    title: { type: String, required: true },
    icon: { type: Object, required: true },
    state: { type: Object, required: true }
})
defineEmits(['retry'])

const scrollEl = ref(null)
const scrolledTop = ref(false)
const canScrollDown = ref(false)
let resizeObserver = null
let mutationObserver = null

function syncScroll() {
    const el = scrollEl.value
    if (!el) {
        scrolledTop.value = false
        canScrollDown.value = false
        return
    }
    const maxScroll = el.scrollHeight - el.clientHeight
    scrolledTop.value = el.scrollTop > 2
    canScrollDown.value = maxScroll > 2 && el.scrollTop < maxScroll - 2
}

function onFocusIn(event) {
    const el = scrollEl.value
    const target = event.target
    if (!el || !target || !el.contains(target)) return
    const containerRect = el.getBoundingClientRect()
    const targetRect = target.getBoundingClientRect()
    if (targetRect.top < containerRect.top) {
        el.scrollTop -= (containerRect.top - targetRect.top) + 8
    } else if (targetRect.bottom > containerRect.bottom) {
        el.scrollTop += (targetRect.bottom - containerRect.bottom) + 8
    }
    syncScroll()
}

function attachObservers() {
    detachObservers()
    const el = scrollEl.value
    if (!el) return
    if (typeof ResizeObserver !== 'undefined') {
        resizeObserver = new ResizeObserver(syncScroll)
        resizeObserver.observe(el)
        if (el.firstElementChild) resizeObserver.observe(el.firstElementChild)
    }
    if (typeof MutationObserver !== 'undefined') {
        mutationObserver = new MutationObserver(syncScroll)
        mutationObserver.observe(el, { childList: true, subtree: true })
    }
    syncScroll()
}

function detachObservers() {
    resizeObserver?.disconnect()
    resizeObserver = null
    mutationObserver?.disconnect()
    mutationObserver = null
}

watch(scrollEl, () => nextTick(attachObservers))
watch(() => [props.state.data, props.state.error, props.state.loading], () => nextTick(syncScroll))
onMounted(() => nextTick(attachObservers))
onUpdated(() => nextTick(syncScroll))
onBeforeUnmount(detachObservers)
</script>

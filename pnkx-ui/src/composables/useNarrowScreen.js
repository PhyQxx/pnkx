import { ref, onMounted, onBeforeUnmount } from 'vue'

/**
 * 响应式窄屏断点状态（默认 <992px，涵盖 768px 平板窄屏）
 * 供 el-table 通过 v-if 真实挂载/卸载次要列，避免 CSS display:none 导致的 <colgroup> 列宽塌缩。
 */
export function useNarrowScreen(breakpoint = 992) {
  const query = `(max-width: ${breakpoint - 0.02}px)`
  const getMatches = () => {
    if (typeof window === 'undefined') return false
    if (typeof window.matchMedia === 'function') {
      return window.matchMedia(query).matches
    }
    return window.innerWidth < breakpoint
  }

  const isNarrow = ref(getMatches())
  let mql = null

  const update = () => {
    const next = getMatches()
    if (isNarrow.value !== next) {
      isNarrow.value = next
    }
  }

  onMounted(() => {
    update()
    if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
      mql = window.matchMedia(query)
      if (typeof mql.addEventListener === 'function') {
        mql.addEventListener('change', update)
      } else if (typeof mql.addListener === 'function') {
        mql.addListener(update)
      }
    }
    if (typeof window !== 'undefined') {
      window.addEventListener('resize', update)
    }
  })

  onBeforeUnmount(() => {
    if (mql) {
      if (typeof mql.removeEventListener === 'function') {
        mql.removeEventListener('change', update)
      } else if (typeof mql.removeListener === 'function') {
        mql.removeListener(update)
      }
    }
    if (typeof window !== 'undefined') {
      window.removeEventListener('resize', update)
    }
  })

  return { isNarrow }
}

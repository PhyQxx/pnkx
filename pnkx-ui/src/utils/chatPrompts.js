import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import request from '@/utils/request'
import { toolMetadata } from '@/utils/aiToolCatalog'
export function useChatPrompts() {
  const route = useRoute()
  const registered = ref([])
  onMounted(async () => {
    try {
      const res = await request({ url: '/ai/tools', method: 'get' })
      if (Array.isArray(res.data)) registered.value = res.data.map(t => t.name)
    } catch { /* show generic conversation only when registry is unavailable */ }
  })
  return computed(() => {
    const path = route.path
    const preferred = /bookkeeping/.test(path) ? ['budget_manage', 'analysis', 'bookkeeping']
      : /note|diary/.test(path) ? ['note', 'life_search', 'diary_analysis']
      : /inventory|shopping/.test(path) ? ['family_inventory', 'shopping_manage']
      : ['bookkeeping', 'todo', 'diary_write', 'analysis']
    const names = [...preferred, ...registered.value].filter((name, i, all) => all.indexOf(name) === i)
    const items = names.filter(name => registered.value.includes(name) && toolMetadata[name]?.example).slice(0, 4)
      .map(name => ({ key: name, label: toolMetadata[name].example, text: toolMetadata[name].example }))
    return items.length ? items : [{ key: 'chat', label: '帮我想几个周末活动', text: '帮我想几个周末活动' }]
  })
}

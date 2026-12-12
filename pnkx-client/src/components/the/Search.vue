<script setup lang="ts">
import { NModal, NCard } from 'naive-ui'
import type { SearchArticle } from '@/types/article'

const { track } = useAnalytics()
const router = useRouter()
const searchStore = useSearchStore()
watch(() => searchStore.showModal, open => { if (open) track('search_open') })
const keyword = ref('')
const articleList = ref<SearchArticle[]>([])

const { $markdownItSearch, $sanitizeHtml } = useNuxtApp()

const { article } = useApi()
// Invalidate immediately, including during the debounce window and modal close.
let searchVersion = 0
let resultOperationId: string | undefined
watch([keyword, () => searchStore.showModal], () => {
  resultOperationId = undefined
  searchVersion++
  articleList.value = []
}, { flush: 'sync' })
onBeforeUnmount(() => { searchVersion++ })
watchDebounced(keyword, async (value) => {
  if (!value.trim() || !searchStore.showModal) return
  const version = searchVersion
  const operationId = crypto.randomUUID()
  track('search_submit', { operationId })
  try {
  const { data, error } = await article.getArticleList({
    searchValue: value.trim(), pageNum: 1, pageSize: 5
  })
  if (version === searchVersion) {
    articleList.value = data.value?.rows ?? []
    resultOperationId = error.value ? undefined : operationId
  }
  track(error.value ? 'search_fail' : 'search_success', { operationId })
  } catch { track('search_fail', { operationId }) }
}, { debounce: 500 })

const onClose = () => {
  keyword.value = ''
  articleList.value = []
}

const gotoArticle = (id: number) => {
  track('search_click', { operationId: resultOperationId, targetId: String(id) })
  searchStore.setModal(false)
  router.push(`/post/${id}`)
}
</script>

<template>
  <n-modal
    v-model:show="searchStore.showModal"
    transform-origin="center"
    display-directive="show"
    @after-leave="onClose"
  >
    <n-card
      class="w-[600px] max-md:mx-5"
      :content-style="{
        padding: '0'
      }"
    >
      <div class="flex items-center px-4">
        <Icon name="ri:search-2-line" size="20" />
        <input
          v-model="keyword"
          style="background-color: var(--n-color-modal)"
          class="ml-3 mr-6 h-14 w-full flex-1 border-none text-base outline-none"
          type="text"
          placeholder="搜索文章"
        />
        <button class="text-xs" @click="searchStore.setModal(false)">ESC</button>
      </div>
      <ul
        class="search-article divide-y divide-blue-200 overflow-y-auto overflow-x-hidden transition-all duration-500 dark:divide-gray-500"
        :class="articleList.length === 0 ? 'max-h-0' : 'max-h-[500px]'"
      >
        <li v-for="item in articleList" :key="item.id" class="p-4">
          <!-- eslint-disable -->
          <h2
            class="mb-2 inline-block cursor-pointer text-base font-semibold underline"
            v-html="$sanitizeHtml(item.title)"
            @click="gotoArticle(item.id)"
          ></h2>
          <p
            class="multiline-ellipsis h-[70px]"
            v-html="$markdownItSearch(item.content)"
          ></p>
          <!-- eslint-enable -->
        </li>
      </ul>
      <template #action>
        <div class="flex items-center justify-end">
          <span class="mr-4">Search by</span>
          <Icon name="material-symbols:location-searching" size="24" />
          <span class="ml-1 text-lg">Pei你看雪</span>
        </div>
      </template>
    </n-card>
  </n-modal>
</template>

import { ref } from 'vue'

// reset 可取代在途请求，翻页防重；慢响应不能覆盖较新的筛选结果。
export function usePagination(fetchPage, { pageSize = 10 } = {}) {
  const items = ref([])
  const total = ref(0)
  const loading = ref(false)
  const finished = ref(false)
  let nextPage = 1
  let sequence = 0

  async function load(reset = false) {
    if (!reset && (loading.value || finished.value)) return
    const current = ++sequence
    loading.value = true
    try {
      const data = await fetchPage({ pageNum: reset ? 1 : nextPage, pageSize })
      if (current !== sequence) return
      const records = data.records || []
      items.value = reset ? records : items.value.concat(records)
      total.value = Number(data.total || 0)
      nextPage = reset ? 2 : nextPage + 1
      finished.value = records.length < pageSize
      return data
    } finally {
      if (current === sequence) loading.value = false
    }
  }

  return { items, total, loading, finished, load }
}

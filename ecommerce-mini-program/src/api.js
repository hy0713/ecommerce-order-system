import { ref } from 'vue'
export const gateway = 'http://127.0.0.1:8080/api/'
export const token = () => uni.getStorageSync('shop-token')
export const go = (name) => uni.navigateTo({ url: '/pages/' + name })
export const tab = (name) => uni.switchTab({ url: '/pages/' + name })
export const toast = (title) => uni.showToast({ title, icon: 'none' })
export const confirmAction = (content) =>
  new Promise((resolve) =>
    uni.showModal({
      title: '请确认',
      content,
      success: (r) => resolve(r.confirm),
      fail: () => resolve(false),
    }),
  )
export function request(path, method = 'GET', data) {
  const auth = token()
  return new Promise((resolve, reject) =>
    uni.request({
      url: gateway + path,
      method,
      data,
      timeout: path.startsWith('agent/') ? 120000 : 15000,
      header: auth ? { Authorization: 'Bearer ' + auth } : {},
      success({ statusCode, data }) {
        if (statusCode === 401 || data?.code === 401) {
          if (auth && auth === token()) {
            uni.removeStorageSync('shop-token')
            go('login')
          }
          reject(Error(data?.message || '请重新登录'))
        } else if (statusCode === 200 && data?.code === 200) resolve(data.data)
        else reject(Error(data?.message || '服务暂不可用，请稍后重试'))
      },
      fail: () => reject(Error('连接失败，请检查网络或网关地址后重试')),
    }),
  )
}
export function useTask() {
  const busy = ref(false),
    error = ref('')
  async function run(fn) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
      await fn()
    } catch (e) {
      error.value = e.message
    } finally {
      busy.value = false
    }
  }
  return { busy, error, run }
}
export function useList() {
  const items = ref([]),
    more = ref(false)
  let page = 0,
    version = 0
  async function load(path, reset = true) {
    const v = ++version
    if (reset) {
      items.value = []
      page = 0
      more.value = false
    }
    const next = page + 1
    try {
      const data = await request(path + '&pageNum=' + next + '&pageSize=10')
      if (v !== version) return
      items.value = items.value.concat(data.records)
      more.value = items.value.length < Number(data.total) && data.records.length > 0
      page = next
    } catch (e) {
      if (v === version) throw e
    }
  }
  return { items, more, load }
}

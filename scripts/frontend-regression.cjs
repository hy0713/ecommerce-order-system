// 离线验证公共请求协议和分页竞态，不启动服务，也不调用模型。
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { readFile } = require('node:fs/promises')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..')
const vue = require('../shop-web/node_modules/vue')

async function load(file, mocks = {}, globals = {}, expose = '') {
  const context = vm.createContext({ console, ...globals })
  const cache = new Map()
  async function moduleAt(filename) {
    if (cache.has(filename)) return cache.get(filename)
    let source = await readFile(filename, 'utf8')
    if (filename.endsWith('.vue')) source = source.match(/<script setup>([\s\S]*?)<\/script>/)[1] + `\nexport { ${expose} }`
    const module = new vm.SourceTextModule(source, { context, identifier: filename })
    cache.set(filename, module)
    await module.link(async (specifier, parent) => {
      if (mocks[specifier]) {
        const exports = mocks[specifier]
        return new vm.SyntheticModule(Object.keys(exports), function () {
          for (const [key, value] of Object.entries(exports)) this.setExport(key, value)
        }, { context })
      }
      return moduleAt(path.resolve(path.dirname(parent.identifier), specifier + '.js'))
    })
    return module
  }
  const module = await moduleAt(path.join(root, file))
  await module.evaluate()
  return module.namespace
}

async function webClient() {
  const clients = [], errors = [], removed = [], routes = []
  const axios = { create(config) {
    const client = { config, interceptors: {
      request: { use(fn) { client.prepare = fn } },
      response: { use(ok, fail) { client.ok = ok; client.fail = fail } }
    } }
    clients.push(client)
    return client
  } }
  const module = await load('shop-web/src/api/request.js', {
    axios: { default: axios },
    'element-plus': { ElMessage: { error: (message) => errors.push(message) } },
    '../router': { default: { push: (route) => routes.push(route) } }
  }, { localStorage: { getItem: () => 'token', removeItem: (key) => removed.push(key) } })
  return { ...module, clients, errors, removed, routes }
}

test('Web: Bearer token and Result parsing share one implementation', async () => {
  const { clients } = await webClient()
  const client = clients[0]
  const request = client.prepare({ headers: {} })
  assert.equal(request.headers.Authorization, 'Bearer token')
  assert.equal(request.headers.ecom_token, undefined)
  assert.equal(client.ok({ data: { code: 200, data: 7 } }).data, 7)
})

test('Web: HTTP and business 401 both clear ordinary login state', async () => {
  const { clients, removed, routes } = await webClient()
  await assert.rejects(clients[0].ok({ data: { code: 401, message: 'expired' } }))
  await assert.rejects(clients[0].fail({ response: { status: 401 } }))
  assert.deepEqual(removed, ['token', 'userInfo', 'token', 'userInfo'])
  assert.deepEqual(routes, ['/login', '/login'])
})

test('Web: AI timeout and optional-login policy remain independent', async () => {
  const { createRequest, removed, routes } = await webClient()
  const client = createRequest({ timeout: 120000, redirectOnUnauthorized: false })
  await assert.rejects(client.ok({ data: { code: 401 } }))
  await assert.rejects(client.fail({ response: { status: 401 } }))
  assert.equal(client.config.timeout, 120000)
  assert.equal(removed.length + routes.length, 0)
})

async function miniClient() {
  const requests = [], removed = [], routes = [], messages = []
  const uni = {
    getStorageSync: () => 'token', request: (options) => requests.push(options),
    removeStorageSync: (key) => removed.push(key),
    showToast: ({ title }) => messages.push(title), reLaunch: ({ url }) => routes.push(url)
  }
  const globals = { uni, getCurrentPages: () => [{ route: 'pages/cart/cart' }], setTimeout: (fn) => fn() }
  const normal = await load('ecommerce-mini-program/src/utils/request.js', {}, globals)
  const agent = await load('ecommerce-mini-program/src/utils/agent.js', {}, globals)
  return { normal: normal.default, agent: agent.default, requests, removed, routes, messages }
}

test('Mini: false query parameter survives PUT with empty body', async () => {
  const { normal, requests } = await miniClient()
  const result = normal.put('/cart/select-all', null, { selected: false })
  const sent = requests[0]
  assert.equal(sent.url, 'http://localhost:8080/api/cart/select-all?selected=false')
  assert.equal(sent.header.Authorization, 'Bearer token')
  sent.success({ statusCode: 200, data: { code: 200, data: 9 } })
  assert.equal(await result, 9)
})

test('Mini: Agent keeps GET/DELETE query calling convention and long timeout', async () => {
  const { agent, requests } = await miniClient()
  for (const method of ['get', 'delete']) {
    const result = agent[method]('/session/list', { page_num: 2 })
    const sent = requests.at(-1)
    assert.equal(sent.url, 'http://localhost:8080/api/agent/session/list?page_num=2')
    assert.equal(sent.timeout, 120000)
    sent.success({ statusCode: 200, data: { code: 200, data: [] } })
    await result
  }
})

test('Mini: ordinary 401 redirects; Agent 401 only prompts', async () => {
  const { normal, agent, requests, removed, routes } = await miniClient()
  let result = normal.get('/cart/list')
  let rejected = assert.rejects(result)
  requests.at(-1).success({ statusCode: 200, data: { code: 401 } })
  await rejected
  assert.equal(removed.length, 2)
  assert.equal(routes.length, 1)
  result = agent.get('/session/list')
  rejected = assert.rejects(result)
  requests.at(-1).success({ statusCode: 401 })
  await rejected
  assert.equal(removed.length, 2)
  assert.equal(routes.length, 1)
})

async function pagination(fetchPage) {
  const { usePagination } = await load('ecommerce-mini-program/src/composables/usePagination.js', {
    vue: { ref: (value) => ({ value }) }
  })
  return usePagination(fetchPage, { pageSize: 2 })
}
const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}

test('Pagination: old filter response cannot replace new results or unlock new request', async () => {
  const old = deferred(), current = deferred()
  let calls = 0
  const state = await pagination(() => ++calls === 1 ? old.promise : current.promise)
  const one = state.load(true), two = state.load(true)
  old.resolve({ records: ['old'] })
  await one
  assert.equal(state.loading.value, true)
  assert.equal(state.items.value.length, 0)
  current.resolve({ records: ['new'], total: 1 })
  await two
  assert.equal(state.items.value[0], 'new')
  assert.equal(state.loading.value, false)
})

test('Pagination: duplicate next-page requests are ignored and short page finishes list', async () => {
  const next = deferred()
  const pages = []
  const state = await pagination(({ pageNum }) => {
    pages.push(pageNum)
    return pageNum === 1 ? { records: [1, 2], total: 3 } : next.promise
  })
  await state.load(true)
  const result = state.load()
  await state.load()
  assert.deepEqual(pages, [1, 2])
  next.resolve({ records: [3], total: 3 })
  await result
  await state.load()
  assert.equal(state.items.value.join(','), '1,2,3')
  assert.equal(state.finished.value, true)
  assert.deepEqual(pages, [1, 2])
})

test('Pagination: failure clears loading and retries the same page', async () => {
  const pages = []
  const state = await pagination(({ pageNum }) => {
    pages.push(pageNum)
    if (pages.length === 1) throw new Error('offline')
    return { records: [1] }
  })
  await assert.rejects(state.load(true))
  assert.equal(state.loading.value, false)
  await state.load()
  assert.deepEqual(pages, [1, 1])
})


async function confirmPage(direct = true) {
  let onLoad
  const sent = [], events = [], routes = []
  const calls = []
  const cart = { items: [{ id: 'cart', productId: '101', quantity: 8, selected: 0 }],
    refresh: async () => { calls.push('refresh') } }
  const request = {
    get: async (url) => url.includes('address') ? [{ id: 'address', isDefault: 1 }]
      : { id: '101', name: 'product', price: 10 },
    post: (url, body) => { const done = deferred(); sent.push({ url, body, done }); return done.promise }
  }
  const module = await load('ecommerce-mini-program/src/pages/order/confirm.vue', {
    vue, '@dcloudio/uni-app': { onLoad: (fn) => { onLoad = fn }, onShow() {}, onUnload() {} },
    pinia: { storeToRefs: () => ({ isLogin: vue.ref(true) }) },
    '../../utils/request': { default: request },
    '../../utils/common': { formatPrice: (v) => v, checkLogin: () => true },
    '../../store/user': { useUserStore: () => ({ isLogin: true }) },
    '../../store/cart': { useCartStore: () => cart }
  }, { uni: { $on: (name, fn) => events.push(fn), showToast() {}, redirectTo: (route) => routes.push(route), $off() {} } },
  'submit, selectedItems, selectedTotal, address')
  await onLoad(direct ? { productId: '101', quantity: '1' } : {})
  return { ...module, sent, cart, calls, events, routes }
}

test('Mini: duplicate submit is blocked, retry keeps key, direct purchase preserves cart', async () => {
  const page = await confirmPage()
  assert.equal(page.selectedItems.value[0].quantity, 1)
  assert.equal(page.selectedTotal.value, 10)
  assert.equal(page.cart.items[0].quantity, 8)
  assert.equal(page.cart.items[0].selected, 0)
  assert.deepEqual(page.calls, [])
  const first = page.submit()
  await page.submit()
  assert.equal(page.sent.length, 1)
  page.sent[0].done.reject(new Error('response lost'))
  await first
  const retry = page.submit()
  assert.equal(page.sent[1].body.requestId, page.sent[0].body.requestId)
  assert.equal(page.sent[1].body.buyNowProductId, '101')
  assert.equal(page.sent[1].body.buyNowQuantity, 1)
  page.sent[1].done.resolve({ id: 'order' })
  await retry
  assert.equal(page.routes[0].url, '/pages/order/detail?id=order')
})

test('Mini: changing address creates a new checkout intent after a failure', async () => {
  const page = await confirmPage()
  const first = page.submit()
  page.sent[0].done.reject(new Error('failed'))
  await first
  page.events[0]({ id: 'other-address' })
  const next = page.submit()
  assert.notEqual(page.sent[1].body.requestId, page.sent[0].body.requestId)
  page.sent[1].done.resolve({ id: 'other-order' })
  await next
})

test('Mini: buy now navigates with explicit intent without any cart writes', async () => {
  let onLoad
  const writes = [], routes = []
  const module = await load('ecommerce-mini-program/src/pages/product/detail.vue', {
    vue, '@dcloudio/uni-app': { onLoad: (fn) => { onLoad = fn } },
    '../../utils/request': { default: { get: async () => ({ id: '101' }), post: (...args) => writes.push(args) } },
    '../../utils/common': { formatPrice: (v) => v, checkLogin: () => true },
    '../../store/cart': { useCartStore: () => ({ refresh: async () => {} }) }
  }, { uni: { navigateTo: (route) => routes.push(route), showToast() {} } }, 'buyNow')
  await onLoad({ id: '101' })
  module.buyNow()
  assert.equal(writes.length, 0)
  assert.equal(routes[0].url, '/pages/order/confirm?productId=101&quantity=1')
})

test('Web: simulate uses direct purchase, blocks double click and reuses failed request ID', async () => {
  const sent = []
  let id = 0
  const module = await load('shop-web/src/views/Order.vue', {
    vue: { ...vue, onMounted() {} },
    'element-plus': { ElMessage: { warning() {}, success() {} }, ElMessageBox: {} },
    '@element-plus/icons-vue': { ArrowRight: {}, Refresh: {}, ShoppingCart: {} },
    '../store/user': { useUserStore: () => ({ userInfo: { role: 'ADMIN' } }) },
    '../api': { addAddress() {}, adminCancelOrder() {}, getOrderDetail() {}, shipOrder() {},
      getAddressList: async () => ({ data: [{ id: 'address', isDefault: 1 }] }),
      getProductPage: async () => ({ data: { records: [] } }),
      getOrderPage: async () => ({ data: { records: [], total: 0 } }),
      createOrder: (body) => { const done = deferred(); sent.push({ body, done }); return done.promise } }
  }, { crypto: { randomUUID: () => `request-${++id}` } }, 'simulate, handleSimulate')
  module.simulate.productId = '101'
  const first = module.handleSimulate()
  await module.handleSimulate()
  assert.equal(sent.length, 1)
  sent[0].done.reject(new Error('lost response'))
  await assert.rejects(first)
  const retry = module.handleSimulate()
  await new Promise(setImmediate)
  assert.equal(sent[1].body.requestId, sent[0].body.requestId)
  assert.equal(sent[1].body.buyNowProductId, '101')
  sent[1].done.resolve({ data: { orderNo: 'order' } })
  await retry
})

test('Web: Dashboard charts use server aggregates independently of recent six orders', async () => {
  const queries = []
  const module = await load('shop-web/src/views/Dashboard.vue', {
    vue: { ...vue, onMounted() {} },
    '@element-plus/icons-vue': { AlarmClock: {}, Coin: {}, Goods: {}, Refresh: {}, Tickets: {} },
    '../components/charts/LineChart.vue': { default: {} },
    '../components/charts/DonutChart.vue': { default: {} },
    '../api': {
      getOrderStats: async () => ({ data: { trend: [{ date: '2026-11-02', amount: 1200 }], statusCounts: { 1: 120, 4: 30 } } }),
      getProductPage: async () => ({ data: { total: 1 } }),
      getOrderPage: async (query) => { queries.push(query); return { data: { records: [] } } }
    }
  }, {}, 'load, trendPoints, donutSegments')
  await module.load()
  assert.equal(queries[0].pageSize, 6)
  assert.equal(module.trendPoints.value[0].value, 1200)
  assert.equal(module.donutSegments.value.find((s) => s.label === '已支付').value, 120)
  assert.equal(module.donutSegments.value.find((s) => s.label === '已取消').value, 30)
})


test('Mini: guest token follows its session, clears on new chat, and stale guest reply cannot enter login session', async () => {
  let onShow
  const sent = []
  const user = vue.reactive({ isLogin: false, token: '' })
  const module = await load('ecommerce-mini-program/src/pages/agent/agent.vue', {
    vue, '@dcloudio/uni-app': { onShow: (fn) => { onShow = fn } },
    pinia: { storeToRefs: () => ({ isLogin: vue.computed(() => user.isLogin) }) },
    '../../store/user': { useUserStore: () => user },
    '../../utils/agent': { default: {
      get: async () => [],
      post: (url, body) => { const done = deferred(); sent.push({ body, done }); return done.promise }
    } }
  }, { uni: { getStorageSync: () => user.token, getSystemInfoSync: () => ({ windowHeight: 600 }) } },
  'input, send, newSession, sessionId, guestToken, messages')
  await onShow()
  module.input.value = 'first'
  const first = module.send()
  sent[0].done.resolve({ session_id: 'guest-session', guest_token: 'capability', answer: 'answer' })
  await first
  module.input.value = 'continue'
  const second = module.send()
  assert.equal(sent[1].body.session_id, 'guest-session')
  assert.equal(sent[1].body.guest_token, 'capability')
  sent[1].done.resolve({ session_id: 'guest-session', guest_token: 'capability', answer: 'answer' })
  await second
  module.newSession()
  assert.equal(module.sessionId.value, null)
  assert.equal(module.guestToken.value, null)
  module.input.value = 'pending guest'
  const old = module.send()
  user.isLogin = true
  user.token = 'logged-in'
  await onShow()
  sent[2].done.resolve({ session_id: 'old-guest', guest_token: 'old-capability', answer: 'old answer' })
  await old
  assert.equal(module.sessionId.value, null)
  assert.equal(module.guestToken.value, null)
  assert.equal(module.messages.value.length, 0)
})

// 离线验证公共请求协议和分页竞态，不启动服务，也不调用模型。
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { readFile } = require('node:fs/promises')
const path = require('node:path')
const vm = require('node:vm')
const root = path.resolve(__dirname, '..')

async function load(file, mocks = {}, globals = {}) {
  const context = vm.createContext({ console, ...globals })
  const cache = new Map()
  async function moduleAt(filename) {
    if (cache.has(filename)) return cache.get(filename)
    const module = new vm.SourceTextModule(await readFile(filename, 'utf8'), { context, identifier: filename })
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

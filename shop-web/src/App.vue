<script setup>
import { ref, computed } from 'vue'
import { api, flatten, money, statuses } from './api'
import Support from './Support.vue'
import MoreActions from './MoreActions.vue'
const tabs = ['经营概览', '订单处理', '商品管理', '商品分类', '智能客服']
const hints = [
  '先建分类、上架商品，再用小程序下单。付款后回到这里发货。',
  '核对收货信息后发货。买家签收后，在已发货列表完成订单。',
  '上架且有库存的商品可以在小程序购买。',
  '先建一级分类，再按需添加子分类。',
  '需要启动 Python 客服服务。',
]
const user = ref(''),
  password = ref(''),
  logged = ref(!!sessionStorage.shopToken)
const tab = ref(0),
  busy = ref(false),
  error = ref(''),
  notice = ref(''),
  page = ref(1),
  total = ref(0)
const rows = ref([]),
  cats = ref([]),
  stats = ref(null),
  filter = ref(''),
  key = ref(''),
  draft = ref(null),
  order = ref(null)
const days = ref(7)
const peak = computed(() => Math.max(1, ...stats.value.trend.slice(-days.value).map((t) => Number(t.amount))))
async function run(task) {
  if (busy.value) return
  busy.value = true
  error.value = notice.value = ''
  try {
    await task()
  } catch (e) {
    logged.value = !!sessionStorage.shopToken
    error.value =
      e.name === 'TypeError' || e.name === 'TimeoutError'
        ? '连接失败，请检查 8080 网关后刷新。'
        : e.message
  } finally {
    busy.value = false
  }
}
async function login() {
  const data = await api('auth/login', 'POST', { username: user.value, password: password.value })
  if (data.userInfo.role !== 'ADMIN') throw Error('请使用管理员账号，买家请前往小程序。')
  sessionStorage.shopToken = data.token
  password.value = ''
  logged.value = true
  await load()
}
async function logout() {
  try {
    await api('auth/logout', 'POST')
  } finally {
    sessionStorage.removeItem('shopToken')
    location.reload()
  }
}
async function load(p = 1) {
  rows.value = []
  total.value = 0
  page.value = p
  if (tab.value === 0) {
    stats.value = await api('order/stats')
    return
  }
  if (tab.value === 4) return
  if (tab.value >= 2) {
    cats.value = flatten(await api('category/tree'))
    if (tab.value === 3) {
      rows.value = cats.value
      return
    }
  }
  const query = new URLSearchParams({ pageNum: p, pageSize: 10 })
  if (filter.value !== '') query.set(tab.value === 1 ? 'orderStatus' : 'status', filter.value)
  if (tab.value === 2 && key.value) query.set('keyword', key.value)
  const data = await api((tab.value === 1 ? 'order' : 'product') + '/page?' + query)
  if (!data.records.length && p > 1) return load(p - 1)
  rows.value = data.records
  total.value = Number(data.total)
}
function go(i, f = '') {
  run(async () => {
    tab.value = i
    filter.value = f
    key.value = ''
    await load()
  })
}
function change(path, method, body, question) {
  if (question && !confirm(question)) return
  run(async () => {
    await api(path, method, body)
    draft.value = order.value = null
    notice.value = '操作成功'
    await load(page.value)
  })
}
function edit(r) {
  draft.value = r
    ? { ...r }
    : { name: '', status: 1, parentId: '0', sort: 0, categoryId: cats.value[0]?.id, stock: 1 }
}
function save() {
  const { id, name, price, stock, icon, description, status, categoryId, parentId, sort } = draft.value
  const product = tab.value === 2
  change(
    (product ? 'product' : 'category') + (id ? '/' + id : ''),
    id ? 'PUT' : 'POST',
    product
      ? { name, price, stock, icon, description, status, categoryId, version: draft.value.version }
      : { name, parentId, sort, status },
  )
}
function advance(r) {
  const action = ['admin-cancel', 'ship', 'complete'][r.orderStatus]
  change(
    'order/' + r.id + '/' + action,
    'POST',
    undefined,
    '确定' + ['取消', '发货', '完成'][r.orderStatus] + '？订单号 ' + r.orderNo,
  )
}
if (logged.value) run(load)
</script>
<template>
  <section v-if="!logged" class="welcome">
    <article>
      <strong>◈　拾单 / SHOP</strong>
      <h1>从第一单开始。</h1>
      <p>上架商品　→　买家付款　→　发货签收</p>
      <div class="parcel">
        <i></i><b>拾单<br />SHOP</b>
      </div>
    </article>
    <form @submit.prevent="run(login)">
      <small>商家工作台</small>
      <h2>管理员登录</h2>
      <label
        >账号<input required autocomplete="username" v-model.trim="user" placeholder="输入管理员账号"
      /></label>
      <label
        >密码<input
          required
          autocomplete="current-password"
          type="password"
          v-model="password"
          placeholder="输入密码"
      /></label>
      <p class="error" role="alert">{{ error }}</p>
      <button class="primary" :disabled="busy">{{ busy ? '正在连接…' : '进入工作台　→' }}</button>
      <p>买家请在微信小程序注册或登录。</p>
    </form>
  </section>
  <div v-else class="shell" :inert="busy ? '' : null">
    <nav>
      <h2>◈　拾单</h2>
      <button v-for="(t, i) in tabs" :class="{ active: i === tab }" @click="go(i)">
        0{{ i + 1 }}　{{ t }}</button
      ><button @click="run(logout)">退出登录 ↗</button>
    </nav>
    <main>
      <header>
        <small>商家工作台　/　{{ tabs[tab] }}</small
        ><button v-if="tab !== 4" @click="run(() => load(page))">↻ 刷新</button>
      </header>
      <h1>{{ tabs[tab] }}</h1>
      <p>{{ hints[tab] }}</p>
      <div role="status">{{ busy ? '正在处理…' : notice }}</div>
      <p class="error" role="alert" v-if="error && !draft && !order">{{ error }}</p>
      <template v-if="tab === 0 && stats">
        <div class="tiles">
          <section
            v-for="(v, k) in {
              今日订单金额: money(stats.todaySales),
              今日订单: stats.todayOrders,
              累计订单金额: money(stats.totalSales),
              累计订单: stats.totalOrders,
            }"
          >
            {{ k }}
            <h2>{{ v }}</h2>
          </section>
        </div>
        <div class="split">
          <section>
            <h3>每日订单金额</h3>
            <header>
              <small>含待支付，已排除取消订单</small
              ><button @click="days = days === 7 ? 30 : 7">近 {{ days }} 天 ⇄</button>
            </header>
            <div class="chart">
              <div v-for="t in stats.trend.slice(-days)">
                <small>{{ t.amount }}</small
                ><i :style="{ height: 3 + (135 * t.amount) / peak + 'px' }"></i>{{ t.date.slice(5) }}
              </div>
            </div>
          </section>
          <section>
            <h3>订单进度</h3>
            <button class="line" v-for="(s, i) in statuses" @click="go(1, i)">
              {{ s }} <b>{{ stats.statusCounts[i] || 0 }}　→</b>
            </button>
          </section>
        </div>
        <p>待补偿任务 {{ stats.pendingCompensations }} 笔 · 持续积压时请联系运维检查库存同步。</p>
      </template>
      <Support v-if="tab === 4" @expired="logged = false" />
      <section v-if="tab > 0 && tab < 4">
        <header>
          <form @submit.prevent="run(load)" class="tools">
            <input v-if="tab === 2" v-model.trim="key" placeholder="按商品名搜索" />
            <select v-if="tab !== 3" v-model="filter" @change="run(load)">
              <option value="">全部状态</option>
              <option v-for="(s, i) in tab === 1 ? statuses : ['已下架', '已上架']" :value="i">
                {{ s }}
              </option>
            </select>
            <button v-if="tab === 2">搜索</button>
          </form>
          <button v-if="tab === 2 && !cats.length" @click="go(3)">先添加分类 →</button>
          <button class="primary" v-else-if="tab >= 2" @click="edit()">
            ＋ 新增{{ tab === 2 ? '商品' : '分类' }}
          </button>
        </header>
        <div class="scroll">
          <table v-if="rows.length">
            <thead>
              <tr>
                <th
                  v-for="h in tab === 1
                    ? ['订单号 / 时间', '收货人', '金额', '状态', '操作']
                    : tab === 2
                      ? ['商品', '分类', '单价 / 库存', '状态', '操作']
                      : ['分类名称', '排序', '状态', '操作']"
                >
                  {{ h }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in rows" :key="r.id">
                <template v-if="tab === 1"
                  ><td>
                    {{ r.orderNo }}<br /><small>{{ r.createTime }}</small>
                  </td>
                  <td>{{ r.receiverName }}</td>
                  <td>{{ money(r.totalAmount) }}</td>
                  <td>
                    <mark>{{ statuses[r.orderStatus] }}</mark>
                  </td>
                  <td>
                    <button @click="run(async () => (order = await api('order/' + r.id)))">
                      查看{{ r.orderStatus < 3 ? '并处理' : '' }}
                    </button>
                  </td></template
                >
                <template v-else
                  ><td>{{ r.label || r.name }}</td>
                  <td v-if="tab === 2">{{ r.categoryName }}</td>
                  <td>{{ tab === 2 ? money(r.price) + ' / ' + r.stock + ' 件' : r.sort }}</td>
                  <td>
                    {{ r.status ? (tab === 2 ? '已上架' : '启用') : tab === 2 ? '已下架' : '停用' }}
                  </td>
                  <td>
                    <div class="row-actions"><button @click="edit(r)">编辑</button
                    ><button
                      v-if="tab === 2"
                      @click="
                        change(
                          'product/' + r.id + '/status?status=' + (1 - r.status),
                          'PUT',
                          undefined,
                          '确定切换 ' + r.name + ' 的上架状态？',
                        )
                      "
                    >
                      {{ r.status ? '下架' : '上架' }}</button>
                    <MoreActions
                      :name="tab === 2 ? '商品' : '分类'"
                      @remove="
                        change(
                          (tab === 2 ? 'product/' : 'category/') + r.id,
                          'DELETE',
                          undefined,
                          '确认删除 ' + r.name + '？',
                        )
                      "
                    />
                    </div>
                  </td></template
                >
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="!busy && !rows.length && !error">暂无记录，请调整筛选条件或添加数据。</p>
        <footer v-if="total">
          共 {{ total }} 条
          <button :disabled="page === 1" @click="run(() => load(page - 1))">上一页</button>{{ page
          }}<button :disabled="page * 10 >= total" @click="run(() => load(page + 1))">下一页</button>
        </footer>
      </section>
      <div class="shade" v-if="draft || order">
        <section role="dialog" aria-modal="true">
          <header>
            <h2>
              {{ order ? '订单详情' : (draft.id ? '编辑' : '新增') + (tab === 2 ? '商品' : '分类') }}
            </h2>
            <button
              :disabled="busy"
              @click="
                draft = order = null; error = ''
              "
            >
              关闭
            </button>
          </header>
          <p class="error">{{ error }}</p>
          <template v-if="order"
            ><mark>{{ statuses[order.orderStatus] }}</mark> {{ order.orderNo }}
            <p>{{ order.receiverName }}　{{ order.receiverPhone }}<br />{{ order.receiverAddress }}</p>
            <div v-for="i in order.items" class="line">
              {{ i.productName }} × {{ i.productQuantity }} <b>{{ money(i.productPrice) }}</b>
            </div>
            <h3>合计 {{ money(order.totalAmount) }}</h3>
            <button class="primary" v-if="order.orderStatus < 3" @click="advance(order)">
              {{ ['取消未付款订单', '确认发货', '已签收，完成订单'][order.orderStatus] }}
            </button></template
          >
          <form v-else @submit.prevent="save">
            <label
              >名称<input v-model.trim="draft.name" required :maxlength="tab === 2 ? 128 : 64"
            /></label>
            <template v-if="tab === 2"
              ><label
                >分类<select required v-model="draft.categoryId">
                  <option v-for="c in cats" :value="c.id">{{ c.label }}</option>
                </select></label
              >
              <div class="tools">
                <label
                  >售价（元）<input
                    type="number"
                    required
                    min=".01"
                    step=".01"
                    v-model="draft.price" /></label
                ><label>库存（件）<input type="number" min="0" required v-model="draft.stock" /></label>
              </div>
              <label
                >主图网址（可选）<input type="url" maxlength="255" v-model.trim="draft.icon" /></label
              ><label>商品介绍<textarea maxlength="1000" v-model="draft.description"></textarea></label
            ></template>
            <template v-else
              ><label
                >上级分类<select v-model="draft.parentId">
                  <option value="0">无，作为一级分类</option>
                  <option v-for="c in cats" :disabled="c.id === draft.id" :value="c.id">
                    {{ c.label }}
                  </option>
                </select></label
              ><label>排序（数值越小越靠前）<input type="number" v-model="draft.sort" /></label
            ></template>
            <label
              >状态<select v-model="draft.status">
                <option :value="1">{{ tab === 2 ? '上架' : '启用' }}</option>
                <option :value="0">{{ tab === 2 ? '下架' : '停用' }}</option>
              </select></label
            ><button class="primary" :disabled="busy">保存</button>
          </form>
        </section>
      </div>
    </main>
  </div>
</template>

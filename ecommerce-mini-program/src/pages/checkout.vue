<script setup>
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { go, request, useTask, confirmAction, tab } from '../api'
import { money, selected, total, checkoutKey, checkoutAttempt, orderBody } from '../commerce'
const rows = ref([]),
  addresses = ref([]),
  address = ref(''),
  ready = ref(false),
  { busy, error, run } = useTask()
let direct, qty, user
onLoad((o) => {
  direct = o.id
  qty = Number(o.qty)
})
async function products() {
  if (!direct) return selected(await request('cart/list'))
  const p = await request('product/' + direct + '/fresh')
  return [
    {
      productId: p.id,
      productName: p.name,
      quantity: qty,
      productPrice: p.price,
      invalid: p.status !== 1 || p.stock < qty || !Number.isInteger(qty) || qty < 1 || qty > 999,
    },
  ]
}
async function load() {
  ready.value = false
  user = (await request('user/info')).id
  addresses.value = await request('user/address/list')
  const list = addresses.value
  address.value = (
    list.find((i) => i.id === address.value) ||
    list.find((i) => i.isDefault) ||
    list[0]
  )?.id
  rows.value = await products()
  if (!rows.value.length || rows.value.some((i) => i.invalid))
    throw Error('没有可结算的商品，请返回检查库存和勾选状态')
  ready.value = true
}
onShow(() => run(load))
async function submit() {
  const id = address.value
  const key = checkoutKey(user, id, rows.value, direct)
  if (!(await confirmAction('提交订单 ' + total(rows.value) + '？提交后还需模拟付款。'))) return
  const latest = await products()
  if (latest.some((i) => i.invalid) || checkoutKey(user, id, latest, direct) !== key) {
    await load()
    throw Error('商品或价格已变化，请重新核对')
  }
  const pending = uni.getStorageSync('pending-order')
  const { requestId } = checkoutAttempt(key, pending)
  uni.setStorageSync('pending-order', { key, requestId })
  const order = await request('order', 'POST', orderBody(id, requestId, direct, qty))
  ready.value = false
  uni.removeStorageSync('pending-order')
  uni.redirectTo({ url: '/pages/order?id=' + order.id, fail: () => tab('orders') })
}
</script>
<template>
  <view class="page"
    ><view class="card">
      <view class="title">1　选择收货地址</view
      ><view
        v-for="a in addresses"
        :key="a.id"
        class="pill"
        :class="{ main: address === a.id }"
        @tap="address = a.id"
        >{{ address === a.id ? '✓ ' : '' }}{{ a.receiverName }}　{{ a.receiverPhone
        }}<view>{{ a.address }}</view></view
      >
      <button @tap="go('address')">
        {{ addresses.length ? '管理地址' : '先添加收货地址 →' }}
      </button></view
    >
    <view class="card"
      ><view class="title">2　核对商品</view>
      <view v-for="i in rows" :key="i.productId" class="row"
        >{{ i.productName }} × {{ i.quantity }}<text>单价 {{ money(i.productPrice) }}</text></view
      >
      <view class="price">合计 {{ total(rows) }}</view></view
    >
    <view v-if="error" class="warn"
      >{{ error }}。如提交超时，请先查看订单。<button @tap="tab('orders')">查看订单</button
      ><button @tap="run(load)">重新加载</button></view
    >
    <button :disabled="!ready || !address || busy" class="main" @tap="run(submit)">
      {{ busy ? '处理中…' : '提交订单' }}
    </button></view
  >
</template>

<script setup>
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request, useTask, go, tab, token, confirmAction } from '../api'
import { money, selected, total, adjustQuantity } from '../commerce'
const rows = ref([]),
  logged = ref(false),
  { busy, error, run } = useTask()
const picked = computed(() => selected(rows.value))
const invalid = computed(() => picked.value.some((i) => i.invalid))
const syncing = computed(() => rows.value.some((i) => i.saving))
const all = computed(() => rows.value.length > 0 && picked.value.length === rows.value.length)
const writes = new Set()
async function refresh() {
  await Promise.allSettled([...writes])
  rows.value = await request('cart/list')
}
onShow(() => {
  logged.value = !!token()
  if (!logged.value) rows.value = []
  else if (!busy.value) {
    rows.value = []
    run(refresh)
  }
})
function step(item, delta) {
  if (busy.value || error.value) return
  const owner = token()
  const write = adjustQuantity(item, delta, (quantity) => {
    if (!owner || token() !== owner) throw Error('登录状态已变化')
    return request('cart/' + item.id + '/quantity', 'PUT', { quantity })
  })
  writes.add(write)
  write.catch((e) => {
    if (rows.value.includes(item)) {
      error.value = e.message
      uni.showToast({ title: '数量未同步，请重新加载', icon: 'none' })
    }
  }).finally(() => writes.delete(write))
}
function change(path, method = 'PUT') {
  if (syncing.value || error.value) return
  run(async () => {
    if (method === 'DELETE' && !(await confirmAction('从购物车移除这件商品？'))) return
    await request('cart/' + path, method)
    await refresh()
  })
}
function checkout() {
  if (!busy.value && !syncing.value && !error.value && picked.value.length && !invalid.value)
    go('checkout')
}
</script>
<template>
  <view class="page dock-page">
    <button v-if="!logged" @tap="go('login')">登录查看购物车</button>
    <template v-else>
      <view v-if="error" class="warn">{{ error }}</view>
      <view v-for="i in rows" :key="i.id" class="card cart-item">
        <view class="cart-head">
          <button class="check" aria-role="checkbox" :aria-checked="!!i.selected" :disabled="busy || syncing || !!error"
            :aria-label="(i.selected ? '取消选择' : '选择') + i.productName"
            @tap="change(i.id + '/selected?selected=' + !i.selected)">
            <text class="circle" :class="{ checked: i.selected }">{{ i.selected ? '✓' : '' }}</text>
          </button>
          <view class="product-link" @tap="i.productStatus === 1 && go('detail?id=' + i.productId)">
            <image v-if="i.productIcon" :src="i.productIcon" mode="aspectFit" @error="i.productIcon = ''" />
            <view v-else class="art">{{ i.productName.slice(0, 1) }}</view>
            <view class="product-copy">
              <view>{{ i.productName }}</view>
              <view v-if="i.productPrice != null" class="price">{{ money(i.productPrice) }}</view>
            </view>
          </view>
        </view>
        <view v-if="i.invalid" class="warn">
          {{ i.productStatus !== 1 ? '商品不可购买，请取消勾选或移除。' : '仅剩 ' + i.stock + ' 件，请调整数量或取消勾选。' }}
        </view>
        <view class="row cart-actions">
          <button class="remove" :disabled="busy || syncing || !!error" @tap="change(i.id, 'DELETE')">移除</button>
          <view class="stepper">
            <button aria-label="减少数量" :disabled="busy || !!error || i.quantity <= 1 || !i.stock || i.productStatus !== 1" @tap="step(i, -1)">−</button>
            <text>{{ i.quantity }}</text>
            <button aria-label="增加数量" :disabled="busy || !!error || i.quantity >= i.stock || i.quantity >= 999 || i.productStatus !== 1" @tap="step(i, 1)">＋</button>
          </view>
        </view>
      </view>
      <view v-if="rows.length" class="dock">
        <button class="check" aria-role="checkbox" :aria-checked="all" :disabled="busy || syncing || !!error" @tap="change('select-all?selected=' + !all)">
          <text class="circle" :class="{ checked: all }">{{ all ? '✓' : '' }}</text>全选
        </button>
        <view v-if="invalid && !syncing" class="amount">请调整失效商品</view>
        <view v-else class="amount">合计<view class="price">{{ total(picked) }}</view></view>
        <button v-if="error" :disabled="busy || syncing" @tap="run(refresh)">重新加载</button>
        <button v-else class="main" :disabled="!picked.length || invalid || busy || syncing" @tap="checkout">
          {{ syncing ? '同步中…' : '结算 (' + picked.length + ')' }}
        </button>
      </view>
      <button v-else-if="error" @tap="run(refresh)">重新加载</button>
      <view v-else-if="busy" class="muted">加载中…</view>
      <button v-else @tap="tab('home')">购物车还是空的，去逛逛 →</button>
    </template>
  </view>
</template>
<style>
.cart-item { padding: 24rpx; }
.cart-head, .product-link, .check { display: flex; align-items: center; }
.product-link { flex: 1; min-width: 0; gap: 22rpx; }
.product-copy { flex: 1; min-width: 0; overflow-wrap: anywhere; font-weight: 600; }
.product-link image, .product-link .art { width: 144rpx; height: 144rpx; font-size: 48rpx; }
button.check, button.remove { padding: 0 8rpx; background: transparent; justify-content: center; gap: 10rpx; }
.circle { width: 38rpx; height: 38rpx; line-height: 38rpx; border: 3rpx solid #99afa5; border-radius: 50%; color: white; }
.checked { background: #10634e; border-color: #10634e; }
button.remove { color: #93432a; }
.cart-actions { margin-bottom: 0; }
</style>

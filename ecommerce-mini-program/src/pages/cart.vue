<script setup>
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request, useTask, go, tab, token, confirmAction } from '../api'
import { money, selected, total } from '../commerce'
const rows = ref([]),
  logged = ref(false),
  { busy, error, run } = useTask()
const picked = computed(() => selected(rows.value))
const invalid = computed(() => picked.value.some((i) => i.invalid))
async function refresh() {
  rows.value = await request('cart/list')
}
onShow(() => {
  logged.value = !!token()
  rows.value = []
  if (logged.value) run(refresh)
})
function change(path, data, method = 'PUT') {
  run(async () => {
    if (method === 'DELETE' && !(await confirmAction('从购物车移除这件商品？'))) return
    await request('cart/' + path, method, data)
    await refresh()
  })
}
</script>
<template>
  <view class="page">
    <button v-if="!logged" @tap="go('login')">登录查看购物车</button>
    <template v-else>
      <view v-if="error" class="warn" @tap="run(refresh)">{{ error }} · 重新加载</view>
      <view v-for="i in rows" :key="i.id" class="card">
        <view class="row"
          ><button
            :class="i.selected ? 'main' : ''"
            @tap="change(i.id + '/selected?selected=' + !i.selected)"
          >
            {{ i.selected ? '✓ 已选' : '选择' }}</button
          ><text @tap="go('detail?id=' + i.productId)">{{ i.productName }}</text></view
        >
        <view class="price">{{ money(i.productPrice) }}</view><view class="warn" v-if="i.invalid"
          >库存不足或已下架，请减少数量或取消勾选。</view
        >
        <view class="row"
          ><button
            :disabled="i.quantity <= 1"
            @tap="change(i.id + '/quantity', { quantity: i.quantity - 1 })"
          >
            −</button
          >{{ i.quantity
          }}<button
            :disabled="i.quantity >= i.stock || i.quantity >= 999"
            @tap="change(i.id + '/quantity', { quantity: i.quantity + 1 })"
          >
            ＋</button
          ><button @tap="change(i.id, null, 'DELETE')">移除</button></view
        ></view
      >
      <view class="card" v-if="rows.length"
        ><view class="row"
          ><button @tap="change('select-all?selected=' + (picked.length !== rows.length))">
            {{ picked.length === rows.length ? '全不选' : '全选' }}</button
          >合计 {{ total(picked) }}</view
        >
        <button
          class="main"
          :disabled="!picked.length || invalid || busy || !!error"
          @tap="go('checkout')"
        >
          去结算（{{ picked.length }} 种）
        </button></view
      >
      <button v-else-if="!busy && !error" @tap="tab('home')">购物车还是空的，去逛逛 →</button></template
    ></view
  >
</template>

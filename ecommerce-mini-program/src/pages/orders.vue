<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { token, go, useTask, useList, tab } from '../api'
import { money, states } from '../commerce'
const { items, load, more } = useList(),
  { busy, error, run } = useTask(),
  logged = ref(false),
  filter = ref(0)
const labels = ['全部', ...states]
function refresh(i, reset = true) {
  run(async () => {
    filter.value = i
    await load('order/page?' + (i ? 'orderStatus=' + (i - 1) : ''), reset)
  })
}
onShow(() => {
  logged.value = !!token()
  if (logged.value) refresh(filter.value)
})
</script>
<template>
  <view class="page"
    ><button v-if="!logged" @tap="go('login')">登录查看订单</button>
    <template v-else
      ><scroll-view scroll-x class="strip"
        ><text
          v-for="(s, i) in labels"
          :key="i"
          :class="filter === i ? 'pill main' : 'pill'"
          @tap="refresh(i)"
          >{{ s }}</text
        ></scroll-view
      >
      <view class="warn" v-if="error" @tap="refresh(filter)">{{ error }} · 重试</view>
      <view v-for="o in items" :key="o.id" class="card" @tap="go('order?id=' + o.id)">
        <view class="row"
          >{{ o.createTime }}<text>{{ states[o.orderStatus] }}</text></view
        >
        <view class="muted">订单号 {{ o.orderNo }}</view>
        <view v-for="i in o.items" :key="i.productId"
          >{{ i.productName }} × {{ i.productQuantity }}</view
        >
        <view class="row"
          ><text class="price">{{ money(o.totalAmount) }}</text
          ><text>{{ o.orderStatus === 0 ? '去付款' : '查看详情' }} →</text></view
        ></view
      >
      <button v-if="more" @tap="refresh(filter, false)">加载更多</button>
      <button v-if="!busy && !items.length && !error" @tap="tab('home')">
        暂无相关订单，去逛逛 →
      </button></template
    ></view
  >
</template>

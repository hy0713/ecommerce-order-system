<script setup>
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { request, confirmAction, useTask, tab } from '../api'
import { money, states, steps } from '../commerce'
const order = ref(null),
  { busy, error, run } = useTask()
let path
onLoad((o) => (path = 'order/' + o.id))
async function load() {
  order.value = await request(path)
}
onShow(() => run(load))
function act(pay) {
  run(async () => {
    if (
      !(await confirmAction(
        pay ? '模拟支付 ' + money(order.value.totalAmount) + '，不会真实扣款。' : '确定取消这笔订单？',
      ))
    )
      return
    order.value = await request(path + (pay ? '/pay' : '/cancel'), 'POST')
  })
}
</script>
<template>
  <view class="page"
    ><view v-if="error" class="warn" @tap="run(load)">{{ error }} · 刷新订单</view>
    <template v-if="order"
      ><view class="hero"
        ><view class="title">{{ states[order.orderStatus] }}</view
        >{{ steps[order.orderStatus] }}</view
      >
      <view class="card"
        >{{ order.receiverName }}　{{ order.receiverPhone
        }}<view>{{ order.receiverAddress }}</view></view
      >
      <view class="card"
        ><view class="muted"
          >订单号 {{ order.orderNo }}<view>{{ order.createTime }}</view></view
        >
        <view v-for="i in order.items" :key="i.productId" class="row"
          >{{ i.productName }} × {{ i.productQuantity
          }}<text>单价 {{ money(i.productPrice) }}</text></view
        ><view class="price">合计 {{ money(order.totalAmount) }}</view>
        <view v-if="order.orderStatus === 0" class="row"
          ><button :disabled="busy" @tap="act(false)">取消订单</button
          ><button class="main" :disabled="busy" @tap="act(true)">模拟付款</button></view
        ></view
      ></template
    >
    <button @tap="tab('orders')">查看订单列表</button></view
  >
</template>

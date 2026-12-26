<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { go, tab, token, request, useTask } from '../api'
import { money } from '../commerce'
const p = ref(null),
  qty = ref(1),
  added = ref(false),
  { busy, error, run } = useTask()
onLoad((o) =>
  run(async () => {
    p.value = await request('product/' + o.id)
  }),
)
function buy(direct) {
  if (!token()) return go('login')
  if (direct) return go('checkout?id=' + p.value.id + '&qty=' + qty.value)
  run(async () => {
    await request('cart', 'POST', { productId: p.value.id, quantity: qty.value })
    added.value = true
  })
}
</script>
<template>
  <view class="page dock-page"
    ><view v-if="error" class="warn">{{ error }}</view
    ><view v-if="p" class="card">
      <image v-if="p.icon" :src="p.icon" mode="aspectFit" @error="p.icon = ''" /><view
        v-else
        class="art"
        >{{ p.name.slice(0, 1) }}</view
      >
      <view class="title">{{ p.name }}</view><view class="price">{{ money(p.price) }}</view
      ><view class="muted">{{ p.description || p.categoryName }} · 库存 {{ p.stock }}</view>
      <template v-if="p.stock > 0 && p.status === 1">
        <view class="row">
          购买数量
          <view class="stepper">
            <button aria-label="减少数量" :disabled="qty <= 1 || busy" @tap="qty--">−</button>
            <text>{{ qty }}</text>
            <button aria-label="增加数量" :disabled="qty >= p.stock || qty >= 999 || busy" @tap="qty++">＋</button>
          </view>
        </view>
        <view class="dock buy-bar">
          <button :disabled="busy" @tap="buy(false)">{{ busy ? '加入中…' : '加入购物车' }}</button>
          <button class="main" :disabled="busy" @tap="buy(true)">立即购买</button>
        </view>
      </template>
      <view v-else>暂不可购买</view>
      <button v-if="added" @tap="tab('cart')">已加入，去购物车结算 →</button>
    </view>
    <button @tap="go('chat')">咨询客服</button>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request, useTask, token, go, tab, confirmAction } from '../api'
const user = ref(null),
  { error, busy, run } = useTask()
onShow(() => {
  user.value = null
  error.value = ''
  if (token()) run(async () => (user.value = await request('user/info')))
})
async function logout() {
  if (!(await confirmAction('确定退出当前账号？'))) return
  try {
    await request('auth/logout', 'POST')
  } finally {
    uni.removeStorageSync('shop-token')
    user.value = null
  }
}
</script>
<template>
  <view class="page"
    ><view class="hero"
      >拾单　/　个人中心<view class="title">{{ user ? user.username : '欢迎来逛逛' }}</view>
      <button v-if="!user" :disabled="busy" @tap="go('login')">登录或注册</button></view
    >
    <view class="warn" v-if="error">{{ error }}</view>
    <view class="card"
      ><view class="row entry" @tap="tab('orders')">我的订单 <text>查看进度 →</text></view>
      <view class="row entry" @tap="go(user ? 'address' : 'login')">收货地址 <text>管理 →</text></view>
      <view class="row entry" @tap="go('chat')">智能客服 <text>咨询 →</text></view></view
    >
    <view class="card"
      >第一次使用？<view class="muted"
        >先注册买家账号，添加地址，再从商店选择商品。下单后点「模拟付款」，随后可在订单页查看发货进度。</view
      ></view
    >
    <button v-if="user" @tap="run(logout)">退出登录</button></view
  >
</template>
<style>
.entry { min-height: 44px; margin: 0; border-bottom: 1px solid #edf0ed; }
.entry:last-child { border-bottom: none; }
</style>

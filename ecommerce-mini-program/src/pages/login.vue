<script setup>
import { ref } from 'vue'
import { request, useTask, toast } from '../api'
const username = ref(''),
  password = ref(''),
  register = ref(false),
  { busy, error, run } = useTask()
async function submit() {
  const data = { username: username.value.trim(), password: password.value }
  if (!data.username || !data.password) throw Error('请填写账号和密码')
  if (register.value) {
    if (data.username.length < 3 || data.password.length < 6) throw Error('账号至少 3 位，密码至少 6 位')
    await request('user/register', 'POST', data)
    register.value = false
  }
  const session = await request('auth/login', 'POST', data)
  if (session.userInfo.role === 'ADMIN') throw Error('管理员请使用网页后台，购物请注册普通账号')
  uni.setStorageSync('shop-token', session.token)
  uni.navigateBack({ success: () => toast('登录成功') })
}
</script>
<template>
  <view class="page"
    ><view class="card"
      ><view class="title">{{ register ? '注册买家账号' : '欢迎回来' }}</view> 账号<input
        maxlength="32"
        placeholder="3 至 32 位用户名"
        v-model="username"
      />密码<input password maxlength="32" v-model="password" placeholder="6 至 32 位密码" />
      <view class="warn" v-if="error">{{ error }}</view><button
        class="main"
        :disabled="busy"
        @tap="run(submit)"
      >
        {{ register ? '注册并登录' : '登录' }}
      </button></view
    >
    <button
      :disabled="busy"
      @tap="
        register = !register; error = ''
      "
    >
      {{ register ? '已有账号，去登录' : '第一次使用？注册账号' }}
    </button></view
  >
</template>

<script setup>
import { ref } from 'vue'
import { request, useTask, token } from '../api'
const messages = ref([]),
  query = ref(''),
  { busy, error, run } = useTask()
let session, guest
async function send() {
  const content = query.value.trim()
  if (!content) return
  const data = await request('agent/chat', 'POST', {
    content,
    session_id: session,
    guest_token: guest,
    ecom_token: token() || undefined,
  })
  guest = data.guest_token || guest
  session = data.session_id
  messages.value.push({ content, answer: data.answer })
  query.value = ''
}
</script>
<template>
  <view class="page"
    ><view class="hero">可以问我商品、下单和配送问题。查询个人订单前请先登录。</view>
    <view class="card" v-for="(m, i) in messages" :key="i"
      ><view class="muted">{{ m.content }}</view
      ><text selectable>{{ m.answer }}</text></view
    >
    <view class="warn" v-if="error">{{ error }}</view>
    <input
      :disabled="busy"
      v-model="query"
      placeholder="例如，怎么取消未付款订单？"
      maxlength="4000"
      @confirm="run(send)"
    />
    <button class="main" :disabled="busy" @tap="run(send)">
      {{ busy ? '正在回答…' : '发送' }}
    </button></view
  >
</template>

<script setup>
import MoreActions from './MoreActions.vue'
import { ref } from 'vue'
import { api } from './api'
const emit = defineEmits(['expired'])
const sessions = ref([]),
  messages = ref([]),
  question = ref(''),
  id = ref(null),
  docs = ref([]),
  error = ref(''),
  busy = ref(false),
  page = ref(1),
  total = ref(0)
async function run(task) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await task()
  } catch (e) {
    error.value = e.message
    if (!sessionStorage.shopToken) emit('expired')
  } finally {
    busy.value = false
  }
}
async function list() {
  sessions.value = await api('agent/session/list')
}
async function documents(p = 1) {
  const data = await api('agent/knowledge/list?page_num=' + p)
  docs.value = data.records
  total.value = data.total
  page.value = p
}
function open(i) {
  run(async () => {
    messages.value = i ? await api('agent/session/' + i + '/messages') : []
    id.value = i
  })
}
async function send() {
  if (!question.value) return
  const content = question.value
  const data = await api('agent/chat', 'POST', {
    content,
    session_id: id.value,
    ecom_token: sessionStorage.shopToken,
  })
  id.value = data.session_id
  messages.value.push({ role: 'user', content }, { role: 'assistant', content: data.answer })
  question.value = ''
  await list()
}
function upload(e) {
  const file = e.target.files[0]
  if (!file) return
  const data = new FormData()
  data.append('file', file)
  e.target.value = ''
  run(async () => {
    await api('agent/knowledge/upload', 'POST', data)
    await documents()
  })
}
function remove(type, i) {
  if (!confirm('确定删除这条记录？')) return
  run(async () => {
    await api('agent/' + type + '/delete/' + i, 'DELETE')
    if (type === 'knowledge') await documents()
    else {
      if (i === id.value) {
        messages.value = []
        id.value = null
      }
      await list()
    }
  })
}
function refresh() {
  run(async () => {
    await list()
    await documents()
  })
}
refresh()
</script>
<template>
  <p class="error">{{ error }}</p>
  <button @click="refresh">{{ busy ? '处理中…' : '刷新客服' }}</button>
  <div class="split">
    <section>
      <header>
        <h3>客服对话</h3>
        <button @click="open(null)">＋ 新会话</button>
      </header>
      <p v-for="m in messages">
        <b>{{ m.role === 'user' ? '我' : '客服' }}　</b>{{ m.content }}
      </p>
      <form @submit.prevent="run(send)">
        <textarea
          v-model.trim="question"
          placeholder="例如，如何查询订单？"
          maxlength="4000"
          :disabled="busy"
        ></textarea
        ><button class="primary" :disabled="busy">发送</button>
      </form>
      <h3>知识库</h3>
      <label>上传文档<input type="file" :disabled="busy" @change="upload" /></label>
      <div class="line" v-for="d in docs">
        {{ d.title }} · {{ d.status_desc }}<MoreActions name="文档" @remove="remove('knowledge', d.id)" />
      </div>
      <button v-if="page > 1" @click="run(() => documents(page - 1))">上一页</button
      ><button v-if="total > page * 10" @click="run(() => documents(page + 1))">下一页</button>
    </section>
    <section>
      <h3>我的会话</h3>
      <div v-for="s in sessions" class="line">
        <button @click="open(s.id)">{{ s.title }}</button
        ><MoreActions name="会话" @remove="remove('session', s.id)" />
      </div>
    </section>
  </div>
</template>

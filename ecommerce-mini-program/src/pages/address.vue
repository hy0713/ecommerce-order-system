<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { request, useTask, confirmAction } from '../api'
import { normalizePhone } from '../commerce'
const list = ref([]),
  form = ref(null),
  { busy, error, run } = useTask()
const path = 'user/address'
async function load() {
  list.value = await request(path + '/list')
}
onShow(() => run(load))
function edit(i) {
  form.value = i
    ? { ...i }
    : { receiverName: '', receiverPhone: '', address: '', isDefault: list.value.length ? 0 : 1 }
}
async function save() {
  const { id, receiverName, address, isDefault } = form.value
  const receiverPhone = normalizePhone(form.value.receiverPhone)
  if (!receiverName.trim() || !address.trim()) throw Error('请填写收货人和详细地址')
  if (!/^1[3-9][0-9]{9}$/.test(receiverPhone)) throw Error('请核对 11 位手机号码')
  await request(path + (id ? '/' + id : ''), id ? 'PUT' : 'POST', {
    receiverName: receiverName.trim(),
    receiverPhone,
    address: address.trim(),
    isDefault,
  })
  form.value = null
  await load()
}
function change(id, del) {
  run(async () => {
    if (del && !(await confirmAction('确认删除此地址？'))) return
    await request(path + '/' + id + (del ? '' : '/default'), del ? 'DELETE' : 'PUT')
    await load()
  })
}
</script>
<template>
  <view class="page">
    <view v-if="error" class="warn">{{ error }}</view>
    <view v-if="form" class="card">
      收货人<input maxlength="32" v-model="form.receiverName" placeholder="真实姓名" /> 联系电话<input
        type="text"
        maxlength="48"
        v-model="form.receiverPhone"
        placeholder="手机号，可粘贴带 +86 的号码"
      />
      详细地址<input maxlength="255" v-model="form.address" placeholder="省、市、区、街道、门牌号" />
      <view class="row"
        >设为默认地址<switch
          :checked="form.isDefault === 1"
          @change="form.isDefault = $event.detail.value ? 1 : 0"
      /></view>
      <view class="row"
        ><button
          :disabled="busy"
          @tap="
            form = null; error = ''
          "
        >
          取消</button
        ><button class="main" :disabled="busy" @tap="run(save)">保存地址</button></view
      ></view
    >
    <template v-else
      ><view v-for="i in list" :key="i.id" class="card"
        >{{ i.isDefault ? '[默认] ' : '' }}{{ i.receiverName }}　{{ i.receiverPhone
        }}<view>{{ i.address }}</view>
        <view class="row"
          ><button v-if="!i.isDefault" @tap="change(i.id, false)">设为默认</button
          ><button @tap="edit(i)">编辑</button><button @tap="change(i.id, true)">删除</button></view
        ></view
      >
      <button class="main" @tap="edit(null)">＋ 新增地址</button
      ><view class="muted">保存后返回上一页即可选择地址。</view></template
    ></view
  >
</template>

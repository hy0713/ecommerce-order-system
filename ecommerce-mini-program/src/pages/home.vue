<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { go, request, useList, useTask } from '../api'
import { money } from '../commerce'
const { items, more, load } = useList(),
  { error, busy, run } = useTask()
const categories = ref([]),
  category = ref(''),
  query = ref('')
let path = ''
function flatten(list) {
  return list.filter((c) => c.status === 1).flatMap((c) => [c, ...flatten(c.children || [])])
}
function search(id, reset = true) {
  run(async () => {
    if (reset) {
      category.value = id
      path =
        'product/page?status=1&keyword=' +
        encodeURIComponent(query.value.trim()) +
        (id ? '&categoryId=' + id : '')
    }
    await load(path, reset)
  })
}
onShow(() => {
  request('category/tree')
    .then((data) => (categories.value = flatten(data)))
    .catch((e) => (error.value = e.message))
  search(category.value)
})
</script>
<template>
  <view class="page">
    <view class="hero"
      >拾单　/　SHOP<view class="title">今天想买点什么？</view>挑选商品 → 填写地址 → 模拟付款</view
    >
    <view class="row"
      ><input
        v-model="query"
        placeholder="搜商品名称"
        confirm-type="search"
        @confirm="search(category)"
      /><button class="main" @tap="search(category)">搜索</button></view
    >
    <scroll-view scroll-x class="strip"
      ><text :class="category ? 'pill' : 'pill main'" @tap="search('')">全部</text
      ><text
        v-for="c in categories"
        :key="c.id"
        :class="category === c.id ? 'pill main' : 'pill'"
        @tap="search(c.id)"
        >{{ c.name }}</text
      ></scroll-view
    >
    <view v-if="error" class="warn" @tap="search(category)">{{ error }} · 点此重试</view>
    <view class="grid"
      ><view class="card" v-for="p in items" :key="p.id" @tap="go('detail?id=' + p.id)">
        <image v-if="p.icon" :src="p.icon" mode="aspectFit" @error="p.icon = ''" /><view
          class="art"
          v-else
          >{{ p.name.slice(0, 1) }}</view
        >
        <view class="muted"
          >{{ p.categoryName }} · {{ p.stock ? '剩 ' + p.stock + ' 件' : '已售罄' }}</view
        >{{ p.name }}<view class="price">{{ money(p.price) }}</view></view
      ></view
    >
    <view class="muted" v-if="busy">加载中…</view
    ><view class="card" v-else-if="!items.length && !error">没有匹配的商品，换个关键词试试。</view>
    <button v-if="more" @tap="search(category, false)">加载更多</button></view
  >
</template>

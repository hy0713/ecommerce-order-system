<template>
  <view class="category-page">
    <!-- 左侧一级分类导航 -->
    <scroll-view class="left-nav" scroll-y>
      <view
        v-for="c in categories"
        :key="c.id"
        class="nav-item"
        :class="{ active: c.id === activeId }"
        @click="switchCategory(c)"
      >{{ c.name }}</view>
    </scroll-view>

    <!-- 右侧商品列表 -->
    <view class="right-goods">
      <goods-grid v-if="goods.length" :goods="goods" />
      <view class="empty" v-else-if="!loading">
        <u-empty text="该分类暂无在售商品" mode="list"></u-empty>
      </view>
      <view class="load-more">{{ loading ? '加载中...' : (finished ? '没有更多了' : '') }}</view>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad, onReachBottom } from '@dcloudio/uni-app'
import request from '../../utils/request'
import { usePagination } from '../../composables/usePagination'

const categories = ref([])
const activeId = ref(null)

const pagination = usePagination((page) => request.get('/product/page', {
  ...page, categoryId: activeId.value, status: 1
}))
const { items: goods, loading, finished } = pagination

onLoad(async () => {
  try {
    const data = await request.get('/category/tree')
    categories.value = (data || []).map((c) => ({ id: c.id, name: c.name }))
    if (categories.value.length) {
      activeId.value = categories.value[0].id
      await loadGoods(true)
    }
  } catch (e) { /* 已提示 */ }
})

async function switchCategory(c) {
  if (c.id === activeId.value) return
  activeId.value = c.id
  // reset 分支必须能打断在途请求，否则切分类只换了高亮、商品还是旧分类的
  await loadGoods(true)
}

async function loadGoods(reset) {
  if (!activeId.value) return
  try {
    await pagination.load(reset)
  } catch (e) { /* 请求封装已提示 */ }
}

onReachBottom(() => loadGoods(false))
</script>

<style lang="scss" scoped>
.category-page {
  display: flex;
  height: 100vh;
  background: $bg-page;
}
.left-nav {
  width: 190rpx;
  height: 100%;
  background: $bg-page;
}
.nav-item {
  padding: 30rpx 20rpx;
  font-size: $fs-body;
  color: $text-2;
  text-align: center;
  border-left: 6rpx solid transparent;
  transition: background 0.18s, color 0.18s;
}
.nav-item.active {
  background: $bg-card;
  color: $brand;
  font-weight: 600;
  border-left-color: $brand;
}
.right-goods {
  flex: 1;
  padding: $gap;
  background: $bg-page;
  height: 100%;
  overflow-y: auto;
}
.empty {
  padding: 100rpx 0;
}
.load-more {
  text-align: center;
  color: $text-3;
  font-size: $fs-note;
  padding: 20rpx 0;
}
</style>

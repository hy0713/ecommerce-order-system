<template>
  <view class="goods-grid">
    <view class="grid-col" v-for="(column, i) in columns" :key="i">
      <goods-card v-for="goods in column" :key="goods.id" :goods="goods" />
    </view>
  </view>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ goods: { type: Array, required: true } })
const columns = computed(() => [
  props.goods.filter((_, i) => i % 2 === 0),
  props.goods.filter((_, i) => i % 2 === 1)
])
</script>

<style lang="scss" scoped>
.goods-grid { display: flex; gap: $gap-sm; }
.grid-col { flex: 1; min-width: 0; }
</style>

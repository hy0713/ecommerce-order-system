<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'

defineProps({ name: String })
const emit = defineEmits(['remove'])
const panel = ref(null)
const trigger = ref(null)
const expanded = ref(false)

const supported = 'popoverTargetElement' in HTMLButtonElement.prototype
onMounted(() => {
  if (supported) trigger.value.popoverTargetElement = panel.value
})
function close() {
  panel.value?.hidePopover()
}
function detach() {
  window.removeEventListener('scroll', close, true)
  window.removeEventListener('resize', close)
}
onBeforeUnmount(detach)
function toggle(event) {
  expanded.value = event.newState === 'open'
  if (!expanded.value) return detach()
  const menu = panel.value
  const rect = trigger.value.getBoundingClientRect()
  menu.style.left = Math.max(8, Math.min(rect.right, innerWidth - 8) - menu.offsetWidth) + 'px'
  menu.style.top = (rect.bottom + menu.offsetHeight + 12 > innerHeight
    ? rect.top - menu.offsetHeight - 6
    : rect.bottom + 6) + 'px'
  window.addEventListener('scroll', close, true)
  window.addEventListener('resize', close)
}
function remove() {
  panel.value.hidePopover()
  trigger.value.focus()
  emit('remove')
}
</script>
<template>
  <details v-if="!supported">
    <summary>更多</summary>
    <button type="button" class="error" @click="emit('remove')">删除{{ name }}</button>
  </details>
  <template v-else>
    <button ref="trigger" class="more" type="button" :aria-label="name + '，更多操作'"
      :aria-expanded="expanded">更多</button>
    <div ref="panel" popover="auto" class="actions-panel" @toggle="toggle">
      <button type="button" class="error" @click="remove">删除{{ name }}</button>
    </div>
  </template>
</template>

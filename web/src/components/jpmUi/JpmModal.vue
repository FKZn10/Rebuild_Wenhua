<script setup lang="ts">
/**
 * JpmModal —— NaiveUI NModal 二次封装
 *
 * 根治要点：
 * 1. 默认 preset="card"：避免无 preset 时 default slot 多 VNode 被包装成 Fragment，
 *    导致 NaiveUI ModalBody 的 getFirstSlotVNodeWithTypedProps 返回 null，弹框不显示
 * 2. 用 useSlots() 判断再透传 #header/#header-extra/#footer 插槽：
 *    避免无条件透传空插槽覆盖 NModal preset="card" 默认的 title 和关闭按钮
 */
import { computed, useAttrs, useSlots } from 'vue';
import { NModal } from 'naive-ui';

defineOptions({
  name: 'JpmModal',
  inheritAttrs: false
});

const attrs = useAttrs();
const slots = useSlots();

// 默认 preset="card"，调用方显式传入时优先用调用方的值
const mergedAttrs = computed(() => ({
  ...attrs,
  preset: (attrs as Record<string, any>).preset ?? 'card'
}));
</script>

<template>
  <NModal v-bind="mergedAttrs">
    <template v-if="slots.header" #header>
      <slot name="header" />
    </template>
    <template v-if="slots['header-extra']" #header-extra>
      <slot name="header-extra" />
    </template>
    <template v-if="slots.footer" #footer>
      <slot name="footer" />
    </template>
    <slot />
  </NModal>
</template>

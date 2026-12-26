<script setup lang="ts">
import { NPopover } from 'naive-ui';

defineOptions({
  name: 'JpmPopover',
  inheritAttrs: false
});
</script>

<template>
  <NPopover v-bind="$attrs">
    <template #trigger>
      <slot name="trigger" />
    </template>
    <template #default>
      <slot />
    </template>
  </NPopover>
</template>

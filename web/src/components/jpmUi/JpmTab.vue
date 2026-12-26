<script setup lang="ts">
import { NTab } from 'naive-ui';

defineOptions({
  name: 'JpmTab',
  __TAB__: true,
  inheritAttrs: false
});
</script>

<template>
  <NTab v-bind="$attrs as any">
    <slot />
  </NTab>
</template>

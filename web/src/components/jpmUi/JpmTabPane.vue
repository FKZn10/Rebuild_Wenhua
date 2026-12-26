<script setup lang="ts">
import { NTabPane } from 'naive-ui';

defineOptions({
  name: 'JpmTabPane',
  __TAB_PANE__: true,
  inheritAttrs: false
});
</script>

<template>
  <NTabPane v-bind="$attrs as any">
    <slot />
  </NTabPane>
</template>

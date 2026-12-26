<script setup lang="ts">
import { NTooltip } from 'naive-ui';

defineOptions({
  name: 'JpmTooltip',
  inheritAttrs: false
});
</script>

<template>
  <NTooltip v-bind="$attrs">
    <template #trigger>
      <slot />
    </template>
  </NTooltip>
</template>

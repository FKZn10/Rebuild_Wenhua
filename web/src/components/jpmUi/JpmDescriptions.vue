<script setup lang="ts">
import { NDescriptions } from 'naive-ui';

defineOptions({
  name: 'NDescriptions',
  inheritAttrs: false
});
</script>

<template>
  <NDescriptions v-bind="$attrs">
    <slot />
  </NDescriptions>
</template>

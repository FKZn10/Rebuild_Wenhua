<script setup lang="ts">
import { NRate } from 'naive-ui';

defineOptions({
  name: 'JpmRate',
  inheritAttrs: false
});
</script>

<template>
  <NRate v-bind="$attrs" />
</template>

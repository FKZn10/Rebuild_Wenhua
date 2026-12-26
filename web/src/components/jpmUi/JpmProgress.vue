<script setup lang="ts">
import { useAttrs } from 'vue';
import { NProgress } from 'naive-ui';

defineOptions({
  name: 'JpmProgress',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NProgress v-bind="{ ...attrs }">
    <slot />
  </NProgress>
</template>

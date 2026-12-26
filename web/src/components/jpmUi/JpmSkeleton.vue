<script setup lang="ts">
import { useAttrs } from 'vue';
import { NSkeleton } from 'naive-ui';

defineOptions({
  name: 'JpmSkeleton',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NSkeleton v-bind="{ ...attrs }">
    <slot />
  </NSkeleton>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NBadge } from 'naive-ui';

defineOptions({
  name: 'JpmBadge',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NBadge v-bind="{ ...attrs }">
    <slot />
  </NBadge>
</template>

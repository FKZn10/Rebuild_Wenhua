<script setup lang="ts">
import { useAttrs } from 'vue';
import { NBreadcrumb } from 'naive-ui';

defineOptions({
  name: 'JpmBreadcrumb',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NBreadcrumb v-bind="{ ...attrs }">
    <slot />
  </NBreadcrumb>
</template>

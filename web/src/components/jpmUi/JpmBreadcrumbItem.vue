<script setup lang="ts">
import { useAttrs } from 'vue';
import { NBreadcrumbItem } from 'naive-ui';

defineOptions({
  name: 'JpmBreadcrumbItem',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NBreadcrumbItem v-bind="{ ...attrs }">
    <slot />
  </NBreadcrumbItem>
</template>

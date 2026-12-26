<script setup lang="ts">
import { useAttrs } from 'vue';
import { NPagination } from 'naive-ui';

defineOptions({
  name: 'JpmPagination',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NPagination v-bind="{ ...attrs }">
    <template #prefix>
      <slot name="prefix" />
    </template>
    <slot />
  </NPagination>
</template>

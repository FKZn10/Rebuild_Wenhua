<script setup lang="ts">
import { useAttrs } from 'vue';
import { NListItem } from 'naive-ui';

defineOptions({
  name: 'JpmListItem',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NListItem v-bind="{ ...attrs }">
    <template #prefix>
      <slot name="prefix" />
    </template>
    <template #suffix>
      <slot name="suffix" />
    </template>
    <slot />
  </NListItem>
</template>

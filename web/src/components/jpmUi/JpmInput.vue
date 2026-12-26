<script setup lang="ts">
import { useAttrs } from 'vue';
import { NInput } from 'naive-ui';

defineOptions({
  name: 'JpmInput',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NInput v-bind="{ ...attrs }">
    <slot />
    <template #prefix>
      <slot name="prefix" />
    </template>
    <template #suffix>
      <slot name="suffix" />
    </template>
  </NInput>
</template>

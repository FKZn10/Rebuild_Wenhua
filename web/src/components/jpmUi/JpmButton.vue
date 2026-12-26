<script setup lang="ts">
import { useAttrs } from 'vue';
import { NButton } from 'naive-ui';

defineOptions({
  name: 'JpmButton',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NButton v-bind="attrs">
    <template #icon>
      <slot name="icon" />
    </template>
    <slot />
  </NButton>
</template>

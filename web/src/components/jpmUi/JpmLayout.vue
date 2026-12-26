<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLayout } from 'naive-ui';

defineOptions({
  name: 'JpmLayout',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLayout v-bind="{ ...attrs }">
    <slot />
  </NLayout>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NConfigProvider } from 'naive-ui';

defineOptions({
  name: 'JpmConfigProvider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NConfigProvider v-bind="{ ...attrs }">
    <slot />
  </NConfigProvider>
</template>

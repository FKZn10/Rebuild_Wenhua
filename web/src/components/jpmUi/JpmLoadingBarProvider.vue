<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLoadingBarProvider } from 'naive-ui';

defineOptions({
  name: 'JpmLoadingBarProvider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLoadingBarProvider v-bind="{ ...attrs }">
    <slot />
  </NLoadingBarProvider>
</template>

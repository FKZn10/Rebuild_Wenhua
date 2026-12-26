<script setup lang="ts">
import { useAttrs } from 'vue';
import { NMessageProvider } from 'naive-ui';

defineOptions({
  name: 'JpmMessageProvider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NMessageProvider v-bind="{ ...attrs }">
    <slot />
  </NMessageProvider>
</template>

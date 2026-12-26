<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDialogProvider } from 'naive-ui';

defineOptions({
  name: 'JpmDialogProvider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDialogProvider v-bind="{ ...attrs }">
    <slot />
  </NDialogProvider>
</template>

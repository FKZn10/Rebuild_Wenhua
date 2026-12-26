<script setup lang="ts">
import { useAttrs } from 'vue';
import { NNotificationProvider } from 'naive-ui';

defineOptions({
  name: 'JpmNotificationProvider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NNotificationProvider v-bind="{ ...attrs }">
    <slot />
  </NNotificationProvider>
</template>

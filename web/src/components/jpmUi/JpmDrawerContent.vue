<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDrawerContent } from 'naive-ui';

defineOptions({
  name: 'JpmDrawerContent',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDrawerContent v-bind="{ ...attrs }">
    <slot />
    <template #header>
      <slot name="header" />
    </template>
    <template #footer>
      <slot name="footer" />
    </template>
  </NDrawerContent>
</template>

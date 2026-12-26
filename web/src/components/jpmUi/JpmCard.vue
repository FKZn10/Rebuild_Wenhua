<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCard } from 'naive-ui';

defineOptions({
  name: 'JpmCard',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCard v-bind="{ ...attrs }">
    <template #header>
      <slot name="header" />
    </template>
    <template #footer>
      <slot name="footer" />
    </template>
    <template #cover>
      <slot name="cover" />
    </template>
    <template #header-extra>
      <slot name="header-extra" />
    </template>
    <slot />
  </NCard>
</template>

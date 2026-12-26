<script setup lang="ts">
import { useAttrs } from 'vue';
import { NPageHeader } from 'naive-ui';

defineOptions({
  name: 'JpmPageHeader',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NPageHeader v-bind="{ ...attrs }">
    <slot />
  </NPageHeader>
</template>

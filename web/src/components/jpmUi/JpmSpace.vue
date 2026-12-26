<script setup lang="ts">
import { useAttrs } from 'vue';
import { NSpace } from 'naive-ui';

defineOptions({
  name: 'JpmSpace',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NSpace v-bind="{ ...attrs }">
    <slot />
  </NSpace>
</template>

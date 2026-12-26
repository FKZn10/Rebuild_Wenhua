<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTree } from 'naive-ui';

defineOptions({
  name: 'JpmTree',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTree v-bind="{ ...attrs }">
    <slot />
  </NTree>
</template>

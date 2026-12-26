<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTag } from 'naive-ui';

defineOptions({
  name: 'JpmTag',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTag v-bind="{ ...attrs }">
    <slot />
  </NTag>
</template>

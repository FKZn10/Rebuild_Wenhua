<script setup lang="ts">
import { useAttrs } from 'vue';
import { NRadio } from 'naive-ui';

defineOptions({
  name: 'JpmRadio',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NRadio v-bind="{ ...attrs }">
    <slot />
  </NRadio>
</template>

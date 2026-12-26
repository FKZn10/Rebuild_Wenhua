<script setup lang="ts">
import { useAttrs } from 'vue';
import { NSpin } from 'naive-ui';

defineOptions({
  name: 'JpmSpin',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NSpin v-bind="{ ...attrs }">
    <slot />
  </NSpin>
</template>

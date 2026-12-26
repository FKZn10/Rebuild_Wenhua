<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDivider } from 'naive-ui';

defineOptions({
  name: 'JpmDivider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDivider v-bind="{ ...attrs }">
    <slot />
  </NDivider>
</template>

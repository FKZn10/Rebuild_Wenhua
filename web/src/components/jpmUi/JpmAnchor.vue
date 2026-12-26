<script setup lang="ts">
import { useAttrs } from 'vue';
import { NAnchor } from 'naive-ui';

defineOptions({
  name: 'JpmAnchor',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NAnchor v-bind="{ ...attrs }">
    <slot />
  </NAnchor>
</template>

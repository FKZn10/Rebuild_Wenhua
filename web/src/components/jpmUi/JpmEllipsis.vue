<script setup lang="ts">
import { useAttrs } from 'vue';
import { NEllipsis } from 'naive-ui';

defineOptions({
  name: 'JpmEllipsis',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NEllipsis v-bind="{ ...attrs }">
    <slot />
  </NEllipsis>
</template>

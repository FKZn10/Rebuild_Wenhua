<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTimeline } from 'naive-ui';

defineOptions({
  name: 'JpmTimeline',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTimeline v-bind="{ ...attrs }">
    <slot />
  </NTimeline>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTimelineItem } from 'naive-ui';

defineOptions({
  name: 'JpmTimelineItem',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTimelineItem v-bind="{ ...attrs }">
    <slot />
  </NTimelineItem>
</template>

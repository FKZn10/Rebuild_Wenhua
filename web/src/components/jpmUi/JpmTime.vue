<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTime } from 'naive-ui';

defineOptions({
  name: 'JpmTime',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTime v-bind="{ ...attrs }">
    <slot />
  </NTime>
</template>

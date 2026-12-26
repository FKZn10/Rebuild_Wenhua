<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTimePicker } from 'naive-ui';

defineOptions({
  name: 'JpmTimePicker',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTimePicker v-bind="{ ...attrs }">
    <slot />
  </NTimePicker>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NColorPicker } from 'naive-ui';

defineOptions({
  name: 'JpmColorPicker',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NColorPicker v-bind="{ ...attrs }">
    <slot />
  </NColorPicker>
</template>

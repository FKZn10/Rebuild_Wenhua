<script setup lang="ts">
import { useAttrs } from 'vue';
import { NSlider } from 'naive-ui';

defineOptions({
  name: 'JpmSlider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NSlider v-bind="{ ...attrs }">
    <slot />
  </NSlider>
</template>

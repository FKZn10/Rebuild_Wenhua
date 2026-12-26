<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCheckbox } from 'naive-ui';

defineOptions({
  name: 'JpmCheckbox',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCheckbox v-bind="{ ...attrs }">
    <slot />
  </NCheckbox>
</template>

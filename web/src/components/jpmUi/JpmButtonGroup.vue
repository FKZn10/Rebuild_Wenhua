<script setup lang="ts">
import { useAttrs } from 'vue';
import { NButtonGroup } from 'naive-ui';

defineOptions({
  name: 'JpmButtonGroup',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NButtonGroup v-bind="{ ...attrs }">
    <slot />
  </NButtonGroup>
</template>

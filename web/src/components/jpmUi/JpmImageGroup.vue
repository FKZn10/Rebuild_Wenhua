<script setup lang="ts">
import { useAttrs } from 'vue';
import { NImageGroup } from 'naive-ui';

defineOptions({
  name: 'JpmImageGroup',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NImageGroup v-bind="{ ...attrs }">
    <slot />
  </NImageGroup>
</template>

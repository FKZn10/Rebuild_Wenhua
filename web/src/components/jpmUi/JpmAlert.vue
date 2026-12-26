<script setup lang="ts">
import { useAttrs } from 'vue';
import { NAlert } from 'naive-ui';

defineOptions({
  name: 'JpmAlert',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NAlert v-bind="{ ...attrs }">
    <slot />
  </NAlert>
</template>

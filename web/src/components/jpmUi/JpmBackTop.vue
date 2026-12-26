<script setup lang="ts">
import { useAttrs } from 'vue';
import { NBackTop } from 'naive-ui';

defineOptions({
  name: 'JpmBackTop',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NBackTop v-bind="{ ...attrs }">
    <slot />
  </NBackTop>
</template>

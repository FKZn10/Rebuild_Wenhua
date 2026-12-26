<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCollapse } from 'naive-ui';

defineOptions({
  name: 'JpmCollapse',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCollapse v-bind="{ ...attrs }">
    <slot />
  </NCollapse>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NScrollbar } from 'naive-ui';

defineOptions({
  name: 'JpmScrollbar',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NScrollbar v-bind="{ ...attrs }">
    <slot />
  </NScrollbar>
</template>

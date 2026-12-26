<script setup lang="ts">
import { useAttrs } from 'vue';
import { NAffix } from 'naive-ui';

defineOptions({
  name: 'JpmAffix',
  inheritAttrs: false
});
const attrs = useAttrs();
</script>

<template>
  <NAffix v-bind="{ ...attrs }">
    <slot />
  </NAffix>
</template>

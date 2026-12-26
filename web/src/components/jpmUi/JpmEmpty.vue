<script setup lang="ts">
import { useAttrs } from 'vue';
import { NEmpty } from 'naive-ui';

defineOptions({
  name: 'JpmEmpty',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NEmpty v-bind="{ ...attrs }">
    <slot />
  </NEmpty>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLayoutContent } from 'naive-ui';

defineOptions({
  name: 'JpmLayoutContent',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLayoutContent v-bind="{ ...attrs }">
    <slot />
  </NLayoutContent>
</template>

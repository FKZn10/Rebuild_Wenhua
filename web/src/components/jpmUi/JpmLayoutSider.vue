<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLayoutSider } from 'naive-ui';

defineOptions({
  name: 'JpmLayoutSider',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLayoutSider v-bind="{ ...attrs }">
    <slot />
  </NLayoutSider>
</template>

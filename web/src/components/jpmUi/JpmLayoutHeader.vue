<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLayoutHeader } from 'naive-ui';

defineOptions({
  name: 'JpmLayoutHeader',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLayoutHeader v-bind="{ ...attrs }">
    <slot />
  </NLayoutHeader>
</template>

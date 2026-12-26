<script setup lang="ts">
import { useAttrs } from 'vue';
import { NLayoutFooter } from 'naive-ui';

defineOptions({
  name: 'JpmLayoutFooter',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NLayoutFooter v-bind="{ ...attrs }">
    <slot />
  </NLayoutFooter>
</template>

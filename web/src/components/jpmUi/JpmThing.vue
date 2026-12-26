<script setup lang="ts">
import { useAttrs } from 'vue';
import { NThing } from 'naive-ui';

defineOptions({
  name: 'JpmThing',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NThing v-bind="{ ...attrs }">
    <slot />
  </NThing>
</template>

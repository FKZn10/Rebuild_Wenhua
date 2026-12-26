<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDynamicTags } from 'naive-ui';

defineOptions({
  name: 'JpmDynamicTags',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDynamicTags v-bind="{ ...attrs }">
    <slot />
  </NDynamicTags>
</template>

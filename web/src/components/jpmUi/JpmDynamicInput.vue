<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDynamicInput } from 'naive-ui';

defineOptions({
  name: 'JpmDynamicInput',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDynamicInput v-bind="{ ...attrs }">
    <slot />
  </NDynamicInput>
</template>

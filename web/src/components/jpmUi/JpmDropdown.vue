<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDropdown } from 'naive-ui';

defineOptions({
  name: 'JpmDropdown',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDropdown v-bind="{ ...attrs }">
    <slot />
  </NDropdown>
</template>

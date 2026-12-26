<script setup lang="ts">
import { useAttrs } from 'vue';
import { NTransfer } from 'naive-ui';

defineOptions({
  name: 'JpmTransfer',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NTransfer v-bind="{ ...attrs }">
    <slot />
  </NTransfer>
</template>

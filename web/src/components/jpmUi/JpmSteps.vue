<script setup lang="ts">
import { NSteps } from 'naive-ui';

defineOptions({
  name: 'JpmSteps',
  inheritAttrs: false
});
</script>

<template>
  <NSteps v-bind="$attrs">
    <slot />
  </NSteps>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCascader } from 'naive-ui';

defineOptions({
  name: 'JpmCascader',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCascader v-bind="{ ...attrs }">
    <slot />
  </NCascader>
</template>

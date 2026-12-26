<script setup lang="ts">
import { useAttrs } from 'vue';
import { NIcon } from 'naive-ui';

defineOptions({
  name: 'JpmIcon',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NIcon v-bind="{ ...attrs }">
    <slot />
  </NIcon>
</template>

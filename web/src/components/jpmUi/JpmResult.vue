<script setup lang="ts">
import { useAttrs } from 'vue';
import { NResult } from 'naive-ui';

defineOptions({
  name: 'JpmResult',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NResult v-bind="{ ...attrs }">
    <slot />
  </NResult>
</template>

<script setup lang="ts">
import { useAttrs } from 'vue';
import { NList } from 'naive-ui';

defineOptions({
  name: 'JpmList',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NList v-bind="{ ...attrs }">
    <template #header>
      <slot name="header" />
    </template>
    <template #footer>
      <slot name="footer" />
    </template>
    <slot />
  </NList>
</template>

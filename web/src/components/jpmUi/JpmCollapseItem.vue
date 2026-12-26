<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCollapseItem } from 'naive-ui';

defineOptions({
  name: 'JpmCollapseItem',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCollapseItem v-bind="{ ...attrs }">
    <slot />
  </NCollapseItem>
</template>

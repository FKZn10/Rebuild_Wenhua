<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCheckboxGroup } from 'naive-ui';

defineOptions({
  name: 'JpmCheckboxGroup',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCheckboxGroup v-bind="{ ...attrs }">
    <slot />
  </NCheckboxGroup>
</template>

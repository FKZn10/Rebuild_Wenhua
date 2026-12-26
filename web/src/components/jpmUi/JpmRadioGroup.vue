<script setup lang="ts">
import { useAttrs } from 'vue';
import { NRadioGroup } from 'naive-ui';

defineOptions({
  name: 'JpmRadioGroup',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NRadioGroup v-bind="{ ...attrs }">
    <slot />
  </NRadioGroup>
</template>

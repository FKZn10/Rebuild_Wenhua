<script setup lang="ts">
import { useAttrs } from 'vue';
import { NDatePicker } from 'naive-ui';

defineOptions({
  name: 'JpmDatePicker',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NDatePicker v-bind="{ ...attrs }">
    <slot />
  </NDatePicker>
</template>

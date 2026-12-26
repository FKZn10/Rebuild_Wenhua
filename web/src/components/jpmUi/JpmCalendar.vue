<script setup lang="ts">
import { useAttrs } from 'vue';
import { NCalendar } from 'naive-ui';

defineOptions({
  name: 'JpmCalendar',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NCalendar v-bind="{ ...attrs }">
    <slot />
  </NCalendar>
</template>

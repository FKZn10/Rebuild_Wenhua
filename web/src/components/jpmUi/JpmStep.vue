<script setup lang="ts">
import { NStep } from 'naive-ui';

defineOptions({
  name: 'NStep',
  inheritAttrs: false
});
</script>

<template>
  <NStep v-bind="$attrs">
    <template v-for="(_, slotName) in $slots" :key="slotName" #[slotName]="slotProps">
      <slot :name="slotName" v-bind="slotProps || {}" />
    </template>
  </NStep>
</template>

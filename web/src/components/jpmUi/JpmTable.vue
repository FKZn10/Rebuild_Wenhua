<script setup lang="ts">
import { NTable } from 'naive-ui';

defineOptions({
  name: 'JpmTable',
  inheritAttrs: false
});
</script>

<template>
  <div>
    <NTable v-bind="$attrs">
      <template v-for="(_, slotName) in $slots" #[slotName]="slotProps" :key="slotName">
        <slot :name="slotName" v-bind="slotProps || {}" />
      </template>
    </NTable>
  </div>
</template>

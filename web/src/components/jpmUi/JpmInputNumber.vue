<script setup lang="ts">
import { useAttrs } from 'vue';
import { NInputNumber } from 'naive-ui';

const attrs = useAttrs();
defineOptions({ inheritAttrs: false });
</script>

<template>
  <NInputNumber v-bind="{ ...attrs }">
    <!-- 透传所有插槽（含默认插槽与具名插槽）到内部 NInputNumber -->
    <template v-for="(_, name) in $slots" #[name]="slotProps">
      <slot :name="name" v-bind="slotProps" />
    </template>
  </NInputNumber>
</template>

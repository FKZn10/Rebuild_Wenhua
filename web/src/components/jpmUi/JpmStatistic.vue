<script setup lang="ts">
import { useAttrs } from 'vue';
import { NStatistic } from 'naive-ui';

defineOptions({
  name: 'JpmStatistic',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NStatistic v-bind="{ ...attrs }">
    <template v-for="(_, slotName) in $slots" #[slotName]="slotProps" :key="slotName">
      <slot :name="slotName" v-bind="slotProps || {}" />
    </template>
  </NStatistic>
</template>

<script setup lang="ts">
import { NDataTable } from 'naive-ui';
import { computed } from 'vue';

defineOptions({
  name: 'JpmDataTable',
  inheritAttrs: false
});

const props = defineProps<{
  columns?: any[];
}>();

// 处理 columns：将 slot 属性转换为 scopedSlots 格式
const processedColumns = computed(() => {
  if (!props.columns) return [];
  return props.columns.map((col: any) => {
    if (col.slot) {
      return {
        ...col,
        scopedSlots: { customRender: col.slot }
      };
    }
    return col;
  });
});
</script>

<template>
  <NDataTable v-bind="$attrs" :columns="processedColumns">
    <template v-for="(_, slotName) in $slots as any" #[slotName]="slotProps" :key="slotName">
      <slot :name="slotName" v-bind="slotProps || {}" />
    </template>
  </NDataTable>
</template>

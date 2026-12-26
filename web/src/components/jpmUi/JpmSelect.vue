<script setup lang="ts">
import { computed, useAttrs } from 'vue';
import { NSelect } from 'naive-ui';

defineOptions({
  name: 'JpmSelect',
  inheritAttrs: false
});

const attrs = useAttrs();

// naive-ui 2.44 起 NSelect 的 on-change 已废弃（传了就 warnOnce），
// 但 change 与 update:value 在组件内部同点同参发出（Select.mjs 中连续调用），
// 这里在包装层把老调用点的 onChange 改写为 onUpdate:value，行为不变、警告消失。
// 注意：不能直接覆盖 onUpdate:value——v-model:value 也走这个 key，必须链式保留。
const selectAttrs = computed(() => {
  const { onChange, ...rest } = attrs;
  if (!onChange) return attrs;
  const originalUpdateValue = rest['onUpdate:value'] as undefined | ((...args: any[]) => void);
  return {
    ...rest,
    'onUpdate:value': (...args: any[]) => {
      originalUpdateValue?.(...args);
      (onChange as (...args: any[]) => void)(...args);
    }
  };
});
</script>

<template>
  <NSelect v-bind="selectAttrs">
    <slot />
  </NSelect>
</template>

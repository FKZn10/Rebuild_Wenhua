<script setup lang="ts">
import { computed, useAttrs } from 'vue';
import { NTreeSelect } from 'naive-ui';

defineOptions({
  name: 'JpmTreeSelect',
  inheritAttrs: false
});

const attrs = useAttrs();

// naive-ui 2.44 起 NTreeSelect 只发 update:value，不再发 change；
// 但项目里大量旧调用点写的是 @change。与 JpmSelect 保持一致，在包装层把
// onChange 改写为 onUpdate:value（链式保留 v-model 的 onUpdate:value），
// 否则 @change 回调永不触发，选择只停留在 v-model、写不进业务模型。
const treeSelectAttrs = computed(() => {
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
  <NTreeSelect v-bind="treeSelectAttrs">
    <slot />
  </NTreeSelect>
</template>

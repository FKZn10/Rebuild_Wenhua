<script setup lang="ts">
import { computed, useAttrs } from 'vue';
import { NFormItem } from 'naive-ui';

/**
 * JpmFormItem —— NaiveUI NFormItem 二次封装
 *
 * 关键点：naive-ui 的 NFormItem 用 `path` prop 注册到父 NForm 用于校验，
 * 而不是 `name`（很多项目里用 Element Plus 习惯写 name，这里兼容两种写法）。
 * 本组件接收 `path`，同时兼容把 `name` 当作 `path` 的别名（fallback），
 * 最终通过 `mergedAttrs` 统一透传给 NFormItem，path 永远是字符串。
 */
const props = defineProps<{
  /** naive-ui 校验路径，强烈建议显式传 */
  path?: string;
}>();

const attrs = useAttrs();

const mergedAttrs = computed(() => {
  const { name, ...rest } = attrs as Record<string, any>;
  return {
    // 优先级：props.path > attrs.name > 透传其他属性
    ...(props.path || name ? { path: props.path || name } : {}),
    ...rest
  };
});
</script>

<template>
  <NFormItem v-bind="mergedAttrs">
    <template v-if="$slots.label" #label>
      <slot name="label" />
    </template>
    <slot />
  </NFormItem>
</template>

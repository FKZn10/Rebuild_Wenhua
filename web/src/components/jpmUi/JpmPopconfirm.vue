<script setup lang="ts">
import { computed, useAttrs } from 'vue';
import { NPopconfirm } from 'naive-ui';

defineOptions({
  name: 'JpmPopconfirm',
  inheritAttrs: false
});

const attrs = useAttrs();

/** 按 key 黑名单过滤透传属性（避免解构产生未使用变量） */
function omitKeys(source: Record<string, any>, keys: string[]): Record<string, any> {
  const result: Record<string, any> = {};
  Object.keys(source).forEach(key => {
    if (!keys.includes(key)) result[key] = source[key];
  });
  return result;
}

/**
 * JpmPopconfirm —— NPopconfirm 薄封装，同时兼容 antd / naive-ui 两套写法：
 *  - antd 写法：`title="确定删除?" @confirm="fn"` + 默认插槽放触发按钮
 *  - naive-ui 写法：`title="..."` + `#trigger` 插槽放触发元素 + `@positive-click`
 *
 * NPopconfirm 既没有 `title` prop，也没有 `confirm` 事件：直接透传会让 title
 * 变成触发元素上的原生 tooltip、@confirm 静默失效（按钮点确认不执行任何逻辑），
 * 因此这里做剥离 + 语义映射。
 */
const passthroughAttrs = computed(() => omitKeys(attrs as Record<string, any>, ['title', 'onConfirm', 'onCancel']));

/** antd `title` → 弹层内容 */
const contentTitle = computed(() => (attrs as Record<string, any>).title);

/** antd `@confirm` / `@cancel` → naive-ui `onPositiveClick` / `onNegativeClick`（显式 naive-ui 事件优先） */
const mergedAttrs = computed(() => {
  const source = attrs as Record<string, any>;
  const rest = passthroughAttrs.value;
  return {
    ...rest,
    onPositiveClick: rest.onPositiveClick || source.onConfirm,
    onNegativeClick: rest.onNegativeClick || source.onCancel
  };
});
</script>

<template>
  <NPopconfirm v-bind="mergedAttrs">
    <template #trigger>
      <!-- 显式 #trigger 优先；未提供时兼容 antd 写法：默认插槽即触发元素 -->
      <slot name="trigger">
        <slot />
      </slot>
    </template>
    <slot name="content">{{ contentTitle }}</slot>
  </NPopconfirm>
</template>

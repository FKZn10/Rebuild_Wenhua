<script setup lang="ts">
import { computed, h, useAttrs } from 'vue';
import type { VNodeChild } from 'vue';
import { NMenu } from 'naive-ui';
import type { MenuOption } from 'naive-ui';
import JpmMenuLabel from './JpmMenuLabel.vue';

defineOptions({
  name: 'JpmMenu',
  inheritAttrs: false
});

const attrs = useAttrs();

/**
 * 默认标签渲染：菜单名称被省略号截断时，悬浮展示完整名称
 *
 * 字符串名称统一交给 JpmMenuLabel 渲染，由其实测宽度决定是否弹出完整名称
 * （未截断的菜单项不弹）；函数式 label 无法测量文本，保持原样渲染
 *
 * 调用方显式传入 render-label 时以其为准，不做覆盖
 */
function renderMenuLabel(option: MenuOption): VNodeChild {
  const { label } = option;

  if (typeof label === 'string') {
    return h(JpmMenuLabel, { text: label });
  }

  if (typeof label === 'function') {
    return label();
  }

  return null;
}

const mergedAttrs = computed(() => ({
  ...attrs,
  ...(attrs.renderLabel ? {} : { renderLabel: renderMenuLabel })
}));
</script>

<template>
  <NMenu v-bind="mergedAttrs">
    <template #label>
      <slot name="label" />
    </template>
    <template #prefix>
      <slot name="prefix" />
    </template>
    <template #suffix>
      <slot name="suffix" />
    </template>
    <slot />
  </NMenu>
</template>

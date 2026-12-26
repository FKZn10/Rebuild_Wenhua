<script setup lang="ts">
/**
 * JpmDrawer —— NaiveUI NDrawer 二次封装
 *
 * 根治要点（历史 bug）：NDrawer 只负责外壳，`title` / `closable` / `#header` 都是
 * **NDrawerContent** 的 props/插槽。旧实现把它们原样 v-bind 给 NDrawer，而 NDrawer
 * 声明了 `inheritAttrs: false` 又不消费这几个键 —— 结果标题、右上角关闭按钮、header 插槽
 * 全部被静默丢弃，页面表现为「抽屉没有标题、也关不掉」。
 *
 * 兼容策略：只有**直接配了 title 或传了 #header** 时才自动包一层 NDrawerContent；
 * 已经自己写 <JpmDrawerContent> 的页面保持原样（否则会套两层 content，
 * 多出一圈 padding 与滚动条）。
 *
 * body-padding：包 content 后 NDrawerContent 默认给内容区 16px padding，而「不包 content」
 * （= 旧行为）是 0。为了不改变已有页面里写死高度的布局（`height - 50` 这类），
 * 这里默认把内容区 padding 归零，需要留白的页面显式传 body-padding。
 */
import { computed, useAttrs, useSlots } from 'vue';
import type { CSSProperties } from 'vue';
import { NDrawer, NDrawerContent } from 'naive-ui';

defineOptions({
  name: 'JpmDrawer',
  inheritAttrs: false
});

const props = withDefaults(
  defineProps<{
    /** 抽屉标题：配置后自动包一层 NDrawerContent（等价于自己写 JpmDrawerContent） */
    title?: string;
    /** 右上角关闭按钮（只有包了 content 才有意义），默认与 NDrawerContent 一致 */
    closable?: boolean;
    /** 内容区 padding（数字按 px）；默认 0，保持「不包 content」时的原样布局 */
    bodyPadding?: string | number;
  }>(),
  {
    title: '',
    closable: true,
    bodyPadding: 0
  }
);

const attrs = useAttrs();
const slots = useSlots();

/** 是否自动包一层 NDrawerContent：配了 title，或调用方传了 header 插槽 */
const wrapContent = computed(() => !!props.title || !!slots.header);

const bodyContentStyle = computed<CSSProperties>(() => ({
  padding: typeof props.bodyPadding === 'number' ? `${props.bodyPadding}px` : props.bodyPadding
}));
</script>

<template>
  <NDrawer v-bind="{ ...attrs }">
    <template v-if="wrapContent">
      <NDrawerContent
        :title="props.title || undefined"
        :closable="props.closable"
        :body-content-style="bodyContentStyle"
      >
        <template v-if="slots.header" #header>
          <slot name="header" />
        </template>
        <slot />
      </NDrawerContent>
    </template>
    <slot v-else />
  </NDrawer>
</template>

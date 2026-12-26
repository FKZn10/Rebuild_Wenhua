<script setup lang="ts">
import { ref } from 'vue';
import { NTooltip } from 'naive-ui';

defineOptions({
  name: 'JpmMenuLabel'
});

const props = defineProps<{
  /** 菜单项名称 */
  text: string;
}>();

const triggerRef = ref<HTMLElement | null>(null);
const showTooltip = ref(false);

/**
 * 悬浮时实测菜单名称是否被省略号截断
 *
 * 截断由 label 自身的 block + ellipsis 承担（见下方样式），
 * 该元素 scrollWidth 大于 clientWidth 即说明文字被截断，此时才补一个完整名称的 tooltip；
 * 未截断的菜单项不显示 tooltip。
 */
function handleMouseEnter() {
  const trigger = triggerRef.value;
  if (!trigger) return;

  /* 折叠态由 NMenu 内置 tooltip 展示完整名称，避免重复提示 */
  if (trigger.closest('.n-menu--collapsed')) return;

  /* 容差 1px：规避子像素取整造成的误差 */
  showTooltip.value = trigger.scrollWidth - trigger.clientWidth > 1;
}

function handleMouseLeave() {
  showTooltip.value = false;
}
</script>

<template>
  <NTooltip :show="showTooltip" trigger="manual" placement="right">
    <template #trigger>
      <span ref="triggerRef" class="jpm-menu-label" @mouseenter="handleMouseEnter" @mouseleave="handleMouseLeave">
        {{ props.text }}
      </span>
    </template>
    {{ props.text }}
  </NTooltip>
</template>

<style>
/*
 * tooltip 的触发元素即浮层定位的基准：
 * 若保持 inline，它的宽度等于「完整文本」宽度（被 ellipsis 裁掉的部分仍然占位），
 * naive 会把浮层定位到完整文本的右边缘，使提示框在菜单项之外空出一大截。
 * 因此把省略号交给自身承担（block + ellipsis），右边缘即等于可见文本右边缘。
 *
 * 此处不加 scoped：触发元素由 NTooltip 的 VTarget 克隆产生，且选择器需跨组件边界命中，
 * 用组件专用 class + 限定展开态来保证作用域可控；折叠态仍由 NMenu 内置 tooltip 负责，样式不动。
 */
.n-menu:not(.n-menu--collapsed) .jpm-menu-label {
  display: block;
  width: 100%;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>

<script setup lang="ts">
/**
 * 卡片分区组件（蓝条标题）
 *
 * 用于「大项内部的小项」以卡片形式展示，标题风格与登录页设置（loginSetting）一致：
 * 左侧蓝色竖条 + 标题文字。
 *
 * 插槽内容通常是主题设置的小项组件（如 ThemeColor），这些组件自身已带一个
 * `JpmDivider` 标题，为避免重复，这里通过 :deep 隐藏插槽内第一个 .n-divider。
 */
defineOptions({
  name: 'CardSection'
});
</script>

<template>
  <JpmCard :bordered="false" size="small" content-style="padding:12px 16px">
    <template #header>
      <div class="flex-y-center gap-8px">
        <div class="w-4px h-16px bg-primary rounded-sm"></div>
        <span class="font-medium"><slot name="title" /></span>
      </div>
    </template>
    <div class="card-section-content">
      <slot />
    </div>
  </JpmCard>
</template>

<style scoped>
.card-section-content :deep(.n-divider:first-child) {
  display: none;
}
</style>

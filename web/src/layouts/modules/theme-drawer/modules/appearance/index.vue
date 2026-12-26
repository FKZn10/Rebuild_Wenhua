<script setup lang="ts">
import ThemeSchema from './modules/theme-schema.vue';
import ThemeColor from './modules/theme-color.vue';
import ThemeRadius from './modules/theme-radius.vue';

interface Props {
  /** 是否显示主题模式切换（light/dark/auto） */
  showThemeSchema?: boolean;
}

defineOptions({
  name: 'AppearanceSettings'
});

withDefaults(defineProps<Props>(), {
  showThemeSchema: true
});
</script>

<template>
  <div class="flex-col-stretch gap-16px">
    <ThemeSchema :show-theme-schema="showThemeSchema" />
    <ThemeColor />
    <ThemeRadius />
  </div>
</template>

<style scoped></style>

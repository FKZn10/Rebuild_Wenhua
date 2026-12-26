<script setup lang="ts">
import { useThemeStore } from '@/store/modules/theme';
const themeStore = useThemeStore();
defineOptions({
  name: 'SystemLogo'
});
interface props {
  width: string;
}
defineProps<props>();
</script>

<template>
  <div class="app-logo">
    <img
      v-if="themeStore.headerImageUrls.logoIconUrl"
      :src="themeStore.headerImageUrls.logoIconUrl"
      alt="logo"
      :style="{ width: width }"
    />
  </div>
</template>

<style scoped>
.app-logo {
  --logo-color-300: rgb(var(--primary-300-color));
  --logo-color-400: rgb(var(--primary-400-color));
  --logo-color-500: rgb(var(--primary-500-color));
  --logo-color-600: rgb(var(--primary-600-color));
  --logo-color-700: rgb(var(--primary-700-color));
}
</style>

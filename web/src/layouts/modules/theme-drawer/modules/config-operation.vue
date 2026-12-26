<script setup lang="ts">
import { useThemeStore } from '@/store/modules/theme';
import { $t } from '@/locales';

defineOptions({
  name: 'ConfigOperation'
});

const themeStore = useThemeStore();

async function handleCopy() {
  const text = themeStore.settingsJson.replace(/"\w+":/g, match => match.replace(/"/g, ''));
  try {
    await navigator.clipboard.writeText(text);
    window.$message?.success($t('theme.configOperation.copySuccessMsg'));
  } catch {
    window.$message?.warning('浏览器不支持自动复制，请手动复制配置');
  }
}

function handleReset() {
  themeStore.resetStore();
  setTimeout(() => {
    window.$message?.success($t('theme.configOperation.resetSuccessMsg'));
  }, 50);
}
</script>

<template>
  <div class="w-full flex justify-between">
    <JpmButton type="error" ghost @click="handleReset">{{ $t('theme.configOperation.resetConfig') }}</JpmButton>
    <JpmButton type="primary" @click="handleCopy">{{ $t('theme.configOperation.copyConfig') }}</JpmButton>
  </div>
</template>

<style scoped></style>

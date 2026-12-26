<script setup lang="ts">
import { useAppStore } from '@/store/modules/app';

import { $t } from '@/locales';

defineOptions({
  name: 'ThemeButton'
});
interface Props {
  iconSize?: number;
}

defineProps<Props>();

const appStore = useAppStore();
</script>

<template>
  <ButtonIcon
    icon="majesticons:color-swatch-line"
    :tooltip-content="$t('icon.themeConfig')"
    :icon-size="iconSize"
    @click="appStore.openThemeDrawer"
  />
</template>

<style scoped></style>

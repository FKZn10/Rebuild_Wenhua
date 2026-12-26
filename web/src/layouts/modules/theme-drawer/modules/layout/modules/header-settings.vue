<script setup lang="ts">
import { useThemeStore } from '@/store/modules/theme';
import { $t } from '@/locales';
import SettingItem from '../../../components/setting-item.vue';
import { swatchesColor } from '../../appearance/js/themColor';

defineOptions({
  name: 'HeaderSettings'
});

const themeStore = useThemeStore();
</script>

<template>
  <JpmDivider>{{ $t('theme.layout.header.title') }}</JpmDivider>
  <TransitionGroup tag="div" name="setting-list" class="flex-col-stretch gap-12px">
    <SettingItem key="bgColor" :label="$t('theme.layout.header.bgColor')">
      <div class="w-90px">
        <JpmColorPicker v-model:value="themeStore.header.bgColor" :show-alpha="false" :swatches="swatchesColor" />
      </div>
    </SettingItem>
    <SettingItem key="logoText" :label="$t('theme.layout.header.logoText')">
      <JpmInput
        v-model:value="themeStore.header.logoText"
        size="small"
        :style="{ width: '160px' }"
        clearable
      />
    </SettingItem>
    <SettingItem key="height" :label="$t('theme.layout.header.height')">
      <NInputNumber v-model:value="themeStore.header.height" size="small" :step="1" class="w-120px" />
    </SettingItem>
    <SettingItem key="breadcrumbVisible" :label="$t('theme.layout.header.breadcrumb.visible')">
      <NSwitch v-model:value="themeStore.header.breadcrumb.visible" />
    </SettingItem>
    <SettingItem
      v-if="themeStore.header.breadcrumb.visible"
      key="breadcrumbIcon"
      :label="$t('theme.layout.header.breadcrumb.showIcon')"
    >
      <JpmSwitch v-model:value="themeStore.header.breadcrumb.showIcon" />
    </SettingItem>
  </TransitionGroup>
</template>

<style scoped>
.setting-list-move,
.setting-list-enter-active,
.setting-list-leave-active {
  --uno: transition-all-300;
}
</style>

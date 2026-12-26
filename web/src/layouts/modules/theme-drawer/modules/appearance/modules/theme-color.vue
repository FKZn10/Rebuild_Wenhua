<script setup lang="ts">
import { useThemeStore } from '@/store/modules/theme';
import { $t } from '@/locales';
import SettingItem from '../../../components/setting-item.vue';
import { swatchesColor } from '../js/themColor';

defineOptions({
  name: 'ThemeColor'
});

const themeStore = useThemeStore();

function handleUpdateColor(color: string, key: App.Theme.ThemeColorKey) {
  themeStore.updateThemeColors(key, color);
}

const swatches: string[] = swatchesColor;
</script>

<template>
  <JpmDivider>{{ $t('theme.appearance.themeColor.title') }}</JpmDivider>
  <div class="flex-col-stretch gap-12px">
    <SettingItem key="recommend-color" :label="$t('theme.appearance.recommendColor')">
      <template #suffix>
        <IconTooltip>
          <p>
            <span class="pr-12px">{{ $t('theme.appearance.recommendColorDesc') }}</span>
            <br />
            <JpmButton
              text
              tag="a"
              href="https://uicolors.app/create"
              target="_blank"
              rel="noopener noreferrer"
              class="text-gray"
            >
              https://uicolors.app/create
            </JpmButton>
          </p>
        </IconTooltip>
      </template>
      <JpmSwitch v-model:value="themeStore.recommendColor" />
    </SettingItem>

    <SettingItem
      v-for="(_, key) in themeStore.themeColors"
      :key="key"
      :label="$t(`theme.appearance.themeColor.${key}`)"
    >
      <template v-if="key === 'info'" #suffix>
        <JpmCheckbox v-model:checked="themeStore.isInfoFollowPrimary">
          {{ $t('theme.appearance.themeColor.followPrimary') }}
        </JpmCheckbox>
      </template>
      <div class="w-90px">
        <JpmColorPicker
          :value="themeStore.themeColors[key]"
          :disabled="key === 'info' && themeStore.isInfoFollowPrimary"
          :show-alpha="false"
          :swatches="swatches"
          @update:value="handleUpdateColor($event, key)"
        />
      </div>
    </SettingItem>
  </div>
</template>

<style scoped></style>

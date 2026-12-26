<script setup lang="ts">
import { computed, watch } from 'vue';
import { themeSchemaRecord } from '@/constants/app';
import { useThemeStore } from '@/store/modules/theme';
import { $t } from '@/locales';
import SettingItem from '../../../components/setting-item.vue';

interface Props {
  /** 是否显示主题模式切换（light/dark/auto） */
  showThemeSchema?: boolean;
}

defineOptions({
  name: 'ThemeSchema'
});

withDefaults(defineProps<Props>(), {
  showThemeSchema: true
});

const themeStore = useThemeStore();
//监听themeStore.sider.inverted变化
watch(
  () => themeStore.sider.inverted,
  newVal => {
    if (newVal == false) {
      themeStore.sider.bgColor = '#ffffff';
    }
  }
);
const icons: Record<UnionKey.ThemeScheme, string> = {
  light: 'material-symbols:sunny',
  dark: 'material-symbols:nightlight-rounded',
  auto: 'material-symbols:hdr-auto'
};

function handleSegmentChange(value: string | number) {
  themeStore.setThemeScheme(value as UnionKey.ThemeScheme);
}

function handleGrayscaleChange(value: boolean) {
  themeStore.setGrayscale(value);
}

function handleColourWeaknessChange(value: boolean) {
  themeStore.setColourWeakness(value);
}

const showSiderInverted = computed(
  () =>
    (!themeStore.darkMode && themeStore.layout.mode.includes('vertical')) ||
    themeStore.layout.mode.includes('top-hybrid-sidebar-main')
);
</script>

<template>
  <template v-if="showThemeSchema">
    <JpmDivider>{{ $t('theme.appearance.themeSchema.title') }}</JpmDivider>
    <div class="i-flex-center">
      <JpmTabs
        type="segment"
        size="small"
        class="relative w-214px"
        :value="themeStore.themeScheme"
        @update:value="handleSegmentChange"
      >
        <JpmTab v-for="(_, key) in themeSchemaRecord" :key="key" :name="key">
          <SvgIcon :icon="icons[key]" class="h-23px text-icon-small" />
        </JpmTab>
      </JpmTabs>
    </div>
  </template>
  <div class="flex-col-stretch gap-16px">
    <Transition name="sider-inverted">
      <SettingItem v-if="showSiderInverted" :label="$t('theme.layout.sider.inverted')">
        <JpmSwitch v-model:value="themeStore.sider.inverted" />
      </SettingItem>
    </Transition>
    <SettingItem :label="$t('theme.appearance.grayscale')">
      <JpmSwitch :value="themeStore.grayscale" @update:value="handleGrayscaleChange" />
    </SettingItem>
    <SettingItem :label="$t('theme.appearance.colourWeakness')">
      <JpmSwitch :value="themeStore.colourWeakness" @update:value="handleColourWeaknessChange" />
    </SettingItem>
  </div>
</template>

<style scoped>
.sider-inverted-enter-active,
.sider-inverted-leave-active {
  --uno: h-22px transition-all-300;
}

.sider-inverted-enter-from,
.sider-inverted-leave-to {
  --uno: translate-x-20px opacity-0 h-0;
}
</style>

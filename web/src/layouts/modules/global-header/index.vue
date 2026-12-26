<script setup lang="ts">
import { useFullscreen } from '@vueuse/core';
import { GLOBAL_HEADER_MENU_ID } from '@/constants/app';
import { useAppStore } from '@/store/modules/app';
import { useThemeStore } from '@/store/modules/theme';
import headerBannerImg from '@/assets/imgs/wenhua-header-banner.jpg';
import GlobalLogo from '../global-logo/index.vue';
import UserAvatar from './components/user-avatar.vue';
import HeaderNotification from './components/header-notification.vue';

defineOptions({
  name: 'GlobalHeader'
});

interface Props {
  showLogo?: App.Global.HeaderProps['showLogo'];
  showMenuToggler?: App.Global.HeaderProps['showMenuToggler'];
  showMenu?: App.Global.HeaderProps['showMenu'];
}

defineProps<Props>();

const appStore = useAppStore();
const themeStore = useThemeStore();
const { isFullscreen, toggle } = useFullscreen();
</script>

<template>
  <!-- 对齐高校智慧基建顶栏：深红渐变通栏 + 中央红砖教学楼与秋林渐变蒙版 + 左上角白色文华校徽 -->
  <div class="wh-red-header relative h-full flex-y-center px-18px shadow-header overflow-hidden">
    <!-- 中央校园建筑实景 + 红色羽化渐变蒙版 -->
    <div class="wh-header-center-banner" aria-hidden="true">
      <img :src="headerBannerImg" alt="" class="wh-header-banner-img" />
      <div class="wh-header-banner-tint"></div>
    </div>

    <!-- 右侧极淡校园科技光环装饰（呼应参考图美术风格） -->
    <svg class="wh-header-deco" viewBox="0 0 280 64" fill="none" aria-hidden="true">
      <circle cx="156" cy="32" r="54" stroke="rgba(255,230,232,0.22)" stroke-width="1" stroke-dasharray="3 4" />
      <circle cx="156" cy="32" r="38" stroke="rgba(255,220,224,0.18)" stroke-width="1" />
      <circle cx="156" cy="32" r="70" stroke="rgba(255,230,232,0.12)" stroke-width="1" />
      <line x1="0" y1="32" x2="100" y2="32" stroke="rgba(255,230,232,0.18)" stroke-width="1" />
      <circle cx="100" cy="32" r="2.5" fill="rgba(255,240,242,0.45)" />
    </svg>

    <!-- 左侧：校徽 + 折叠 + 项目切换 -->
    <div class="relative z-2 h-full flex-y-center flex-none">
      <GlobalLogo v-if="showLogo" class="h-full flex-none mr-14px" />
      <MenuToggler
        v-if="showMenuToggler"
        :collapsed="appStore.siderCollapse"
        :icon-size="themeStore.header.iconSize"
        class="text-white"
        @click="appStore.toggleSiderCollapse"
      />
      <HeaderProjectSwap :icon-size="themeStore.header.iconSize" />
    </div>

    <div v-if="showMenu" :id="GLOBAL_HEADER_MENU_ID" class="relative z-2 h-full flex-y-center flex-1-hidden"></div>
    <div v-else class="relative z-2 flex-1"></div>

    <!-- 右侧：通知 + 全屏 + 用户 -->
    <div class="relative z-2 h-full flex-y-center justify-end gap-6px text-white">
      <HeaderNotification :icon-size="themeStore.header.iconSize" />
      <FullScreen
        v-if="!appStore.isMobile"
        :full="isFullscreen"
        :icon-size="themeStore.header.iconSize"
        @click="toggle"
      />
      <UserAvatar :icon-size="themeStore.header.iconSize" />
    </div>
  </div>
</template>

<style scoped>
.wh-red-header {
  background: linear-gradient(90deg, #5b0a14 0%, #871521 24%, #a11d2a 50%, #871521 76%, #590a13 100%);
  color: #ffffff;
  border-bottom: 1px solid rgba(255, 224, 224, 0.16);
}

.wh-header-center-banner {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 51%;
  transform: translateX(-50%);
  width: clamp(540px, 48vw, 760px);
  height: 100%;
  pointer-events: none;
  z-index: 0;
  overflow: hidden;
  -webkit-mask-image: linear-gradient(
    90deg,
    transparent 0%,
    rgba(0, 0, 0, 0.28) 7%,
    rgba(0, 0, 0, 0.88) 15%,
    #000 22%,
    #000 78%,
    rgba(0, 0, 0, 0.88) 85%,
    rgba(0, 0, 0, 0.28) 93%,
    transparent 100%
  );
  mask-image: linear-gradient(
    90deg,
    transparent 0%,
    rgba(0, 0, 0, 0.28) 7%,
    rgba(0, 0, 0, 0.88) 15%,
    #000 22%,
    #000 78%,
    rgba(0, 0, 0, 0.88) 85%,
    rgba(0, 0, 0, 0.28) 93%,
    transparent 100%
  );
}

.wh-header-banner-img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: cover;
  object-position: center 72%;
  filter: saturate(1.05) contrast(1.03);
}

.wh-header-banner-tint {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(
      90deg,
      rgba(122, 16, 26, 0.62) 0%,
      rgba(155, 26, 38, 0.16) 11%,
      transparent 20%,
      transparent 80%,
      rgba(155, 26, 38, 0.16) 89%,
      rgba(122, 16, 26, 0.62) 100%
    ),
    linear-gradient(180deg, rgba(90, 10, 18, 0.12) 0%, transparent 24%, transparent 78%, rgba(90, 10, 18, 0.24) 100%);
}

.wh-header-deco {
  position: absolute;
  right: 110px;
  top: 0;
  height: 100%;
  width: 280px;
  pointer-events: none;
  z-index: 1;
}

.wh-red-header :deep(button),
.wh-red-header :deep(.n-button),
.wh-red-header :deep(.n-icon),
.wh-red-header :deep(svg:not(.wh-header-deco)) {
  color: #ffffff;
}

@media (max-width: 960px) {
  .wh-header-center-banner {
    width: 62vw;
    opacity: 0.75;
  }

  .wh-header-deco {
    display: none;
  }
}
</style>

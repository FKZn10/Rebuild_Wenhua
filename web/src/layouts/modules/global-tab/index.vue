<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { useElementBounding } from '@vueuse/core';
import { PageTab } from '@sa/materials';
import { useAppStore } from '@/store/modules/app';
import { useThemeStore } from '@/store/modules/theme';
import { useTabStore } from '@/store/modules/tab';
import { isPC } from '@/utils/agent';
import BetterScroll from '@/components/custom/better-scroll.vue';
import ContextMenu from './context-menu.vue';

defineOptions({
  name: 'GlobalTab'
});

const route = useRoute();
const appStore = useAppStore();
const themeStore = useThemeStore();
const tabStore = useTabStore();

const bsWrapper = ref<HTMLElement>();
const { width: bsWrapperWidth, left: bsWrapperLeft } = useElementBounding(bsWrapper);
const bsScroll = ref<InstanceType<typeof BetterScroll>>();
const tabRef = ref<HTMLElement>();
const isPCFlag = isPC();

const TAB_DATA_ID = 'data-tab-id';
const MIDDLE_MOUSE_BUTTON = 1;
const RIGHT_MOUSE_BUTTON = 2;

type TabNamedNodeMap = NamedNodeMap & {
  [TAB_DATA_ID]: Attr;
};

async function scrollToActiveTab() {
  await nextTick();
  if (!tabRef.value) return;

  const { children } = tabRef.value;
  for (let i = 0; i < children.length; i += 1) {
    const child = children[i];
    const { value: tabId } = (child.attributes as TabNamedNodeMap)[TAB_DATA_ID];
    if (tabId === tabStore.activeTabId) {
      const { left, width } = child.getBoundingClientRect();
      const clientX = left + width / 2;
      setTimeout(() => scrollByClientX(clientX), 50);
      break;
    }
  }
}

function scrollByClientX(clientX: number) {
  const currentX = clientX - bsWrapperLeft.value;
  const deltaX = currentX - bsWrapperWidth.value / 2;
  if (bsScroll.value?.instance) {
    const { maxScrollX, x: leftX, scrollBy } = bsScroll.value.instance;
    const rightX = maxScrollX - leftX;
    const update = deltaX > 0 ? Math.max(-deltaX, rightX) : Math.min(-deltaX, -leftX);
    scrollBy(update, 0, 300);
  }
}

function getContextMenuDisabledKeys(tabId: string) {
  const disabledKeys: App.Global.DropdownKey[] = [];
  if (tabStore.isTabRetain(tabId)) {
    disabledKeys.push('closeCurrent', 'closeLeft');
  }
  return disabledKeys;
}

function handleCloseTab(tab: App.Global.Tab) {
  tabStore.removeTab(tab.id);
}

function handleMousedown(e: MouseEvent, tab: App.Global.Tab) {
  if (e.button !== MIDDLE_MOUSE_BUTTON || !themeStore.tab.closeTabByMiddleClick) return;
  if (tabStore.isTabRetain(tab.id)) return;
  e.preventDefault();
  handleCloseTab(tab);
}

function switchTab(e: MouseEvent, tab: App.Global.Tab) {
  if ([MIDDLE_MOUSE_BUTTON, RIGHT_MOUSE_BUTTON].includes(e.button)) return;
  tabStore.switchRouteByTab(tab);
}

async function refresh() {
  appStore.reloadPage(500);
}

interface DropdownConfig {
  visible: boolean;
  x: number;
  y: number;
  tabId: string;
}

const dropdown: DropdownConfig = reactive({
  visible: false,
  x: 0,
  y: 0,
  tabId: ''
});

let isClickContextMenu = false;

function handleDropdownVisible(visible: boolean | undefined) {
  if (!isClickContextMenu) {
    dropdown.visible = Boolean(visible);
  }
}

function handleContextMenu(e: MouseEvent, tabId: string) {
  e.preventDefault();
  const { clientX, clientY } = e;
  isClickContextMenu = true;
  const duration = dropdown.visible ? 120 : 0;
  dropdown.visible = false;
  setTimeout(() => {
    dropdown.visible = true;
    dropdown.x = clientX;
    dropdown.y = clientY;
    dropdown.tabId = tabId;
    isClickContextMenu = false;
  }, duration);
}

function removeFocus() {
  (document.activeElement as HTMLElement)?.blur();
}

watch(
  () => route.fullPath,
  () => tabStore.addTab(route)
);
watch(
  () => tabStore.activeTabId,
  () => scrollToActiveTab()
);

tabStore.initTabStore(route);
</script>

<template>
  <DarkModeContainer class="chrome-tab-shell size-full flex-y-center px-16px">
    <div ref="bsWrapper" class="h-full flex-1-hidden">
      <BetterScroll ref="bsScroll" :options="{ scrollX: true, scrollY: false, click: !isPCFlag }" @click="removeFocus">
        <div ref="tabRef" class="h-full flex items-end pr-18px">
          <PageTab
            v-for="tab in tabStore.tabs"
            :key="tab.id"
            :[TAB_DATA_ID]="tab.id"
            mode="chrome"
            :dark-mode="themeStore.darkMode"
            :active="tab.id === tabStore.activeTabId"
            :active-color="themeStore.themeColor"
            :closable="!tabStore.isTabRetain(tab.id)"
            class="chrome-tab-item"
            @pointerdown="switchTab($event, tab)"
            @mousedown="handleMousedown($event, tab)"
            @close="handleCloseTab(tab)"
            @contextmenu="handleContextMenu($event, tab.id)"
          >
            <div class="chrome-tab-label">{{ tab.label }}</div>
          </PageTab>
        </div>
      </BetterScroll>
    </div>
    <div class="flex items-center gap-4px pl-8px">
      <ReloadButton :loading="!appStore.reloadFlag" @click="refresh" />
      <FullScreen :full="appStore.fullContent" @click="appStore.toggleFullContent" />
    </div>
  </DarkModeContainer>
  <ContextMenu
    :visible="dropdown.visible"
    :tab-id="dropdown.tabId"
    :disabled-keys="getContextMenuDisabledKeys(dropdown.tabId)"
    :x="dropdown.x"
    :y="dropdown.y"
    @update:visible="handleDropdownVisible"
  />
</template>

<style scoped>
.chrome-tab-shell {
  background: #ffffff;
  border-bottom: 1px solid #ebeef5;
}

/* 对齐截图 Chrome 抽屉式标签栏，同时拉宽左右内边距与字距，彻底解决字体发挤 */
.chrome-tab-item {
  font-size: 13px;
  letter-spacing: 0.02em;
}

:deep(.chrome-tab-item) {
  padding-left: 22px !important;
  padding-right: 22px !important;
  gap: 10px !important;
}

.chrome-tab-label {
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 0 2px;
}
</style>

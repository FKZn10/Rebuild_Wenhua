<script lang="ts" setup>
import { computed, ref } from 'vue';
import { useThemeStore } from '@/store/modules/theme';
import { useProjectStore } from '@/store/modules/project';

defineOptions({ name: 'HeaderProjectSwap' });

interface Props {
  iconSize?: number;
}

const props = withDefaults(defineProps<Props>(), {
  iconSize: 1
});

const themeStore = useThemeStore();
const projectStore = useProjectStore();
const popverVisible = ref(false);
const keyword = ref('');

const sizeInEm = computed(() => props.iconSize || 1);
const primaryColor = computed(() => themeStore.themeColor);
const displayName = computed(() => projectStore.currentProject?.projectName || '项目级平台');
const hasSelected = computed(() => projectStore.currentProjectId !== null);

const filteredList = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) return projectStore.projects;
  return projectStore.projects.filter(
    item => item.projectName.toLowerCase().includes(kw) || item.projectCode.toLowerCase().includes(kw)
  );
});

function selectProject(id: number) {
  projectStore.selectProject(id);
  popverVisible.value = false;
}

function backToPlatform() {
  projectStore.selectProject(null);
  popverVisible.value = false;
}
</script>

<template>
  <JpmPopover
    :show="popverVisible"
    trigger="click"
    placement="bottom-start"
    :style="{ padding: 0 }"
    @update:show="(val: boolean) => (popverVisible = val)"
  >
    <template #trigger>
      <button type="button" class="swap-trigger" :style="{ fontSize: `${sizeInEm}em` }">
        <SvgIcon icon="mdi:swap-horizontal" class="text-15px opacity-90" />
        <span class="swap-trigger__name">{{ displayName }}</span>
        <SvgIcon icon="mdi:chevron-down" class="text-15px opacity-80" />
      </button>
    </template>

    <div class="swap-panel" :style="{ '--swap-primary': primaryColor }">
      <div class="swap-search">
        <SvgIcon icon="mdi:magnify" class="swap-search__icon" />
        <input v-model="keyword" class="swap-search__input" placeholder="搜索项目名称或编号" />
      </div>

      <div class="swap-list">
        <div v-if="!filteredList.length" class="swap-tip">暂无匹配的项目</div>
        <template v-else>
          <button
            v-for="item in filteredList"
            :key="item.id"
            type="button"
            class="swap-item"
            :class="{ 'swap-item--active': item.id === projectStore.currentProjectId }"
            @click="selectProject(item.id)"
          >
            <span class="swap-item__name">{{ item.projectCode }} · {{ item.projectName }}</span>
            <SvgIcon v-if="item.id === projectStore.currentProjectId" icon="mdi:check" class="swap-item__check" />
          </button>
        </template>
      </div>

      <template v-if="hasSelected">
        <div class="swap-divider"></div>
        <button type="button" class="swap-back" @click="backToPlatform">
          <SvgIcon icon="mdi:arrow-left" />
          <span>返回项目级平台（全部项目）</span>
        </button>
      </template>
    </div>
  </JpmPopover>
</template>

<style scoped>
.swap-trigger {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 280px;
  height: 30px;
  padding: 0 10px;
  margin-left: 6px;
  border: none;
  border-radius: 6px;
  background-color: transparent;
  color: #ffffff;
  font-size: 13px;
  cursor: pointer;
  transition: background-color 0.15s;
}
.swap-trigger:hover {
  background-color: rgba(255, 255, 255, 0.16);
}
.swap-trigger__name {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.swap-panel {
  width: 340px;
  padding: 4px 0 2px;
  font-size: 13px;
  color: #1f2937;
}
.swap-search {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  border-bottom: 1px solid #eef0f3;
}
.swap-search__icon {
  font-size: 15px;
  color: #9ca3af;
}
.swap-search__input {
  flex: 1;
  border: none;
  outline: none;
  font-size: 13px;
}
.swap-list {
  max-height: 240px;
  overflow-y: auto;
  padding: 6px;
}
.swap-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: 5px;
  background: transparent;
  color: #374151;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}
.swap-item:hover {
  background-color: #f3f4f6;
}
.swap-item--active {
  color: var(--swap-primary);
  background-color: rgba(100, 108, 255, 0.1);
  font-weight: 500;
}
.swap-item__name {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.swap-item__check {
  font-size: 15px;
}
.swap-tip {
  padding: 18px 12px;
  text-align: center;
  color: #9ca3af;
}
.swap-divider {
  height: 1px;
  margin: 2px 0;
  background-color: #eef0f3;
}
.swap-back {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 8px 14px;
  border: none;
  background: transparent;
  color: #4b5563;
  font-size: 12.5px;
  cursor: pointer;
}
.swap-back:hover {
  color: var(--swap-primary);
  background-color: #f9fafb;
}
</style>

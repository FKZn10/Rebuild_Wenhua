<script lang="ts" setup>
import { computed, h, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import type { DataTableColumns } from 'naive-ui';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { useAuthStore } from '@/store/modules/auth';
import {
  fetchDoneTasksApi,
  fetchPendingCoordinationsApi,
  fetchTodoTasksApi,
  type WfCoordinationVO,
  type WfTaskVO
} from '@/service/api/campus';
import { formatWan, formatYuan, renderUserAvatarCell } from '@/utils/common';
import type { DemoContract } from '@/mock/fundGuardData';
import wenhuaBannerImg from '@/assets/imgs/wenhua-header-banner.jpg';
import wenhuaCampusBg from '@/assets/imgs/wenhua-campus-bg.jpg';
import projectImg1 from '@/assets/imgs/project-1.png';
import projectImg2 from '@/assets/imgs/project-2.png';

defineOptions({ name: 'home' });

const router = useRouter();
const fgStore = useFundGuardStore();
const projectStore = useProjectStore();
const authStore = useAuthStore();

const PROJECT_THUMBS = [wenhuaBannerImg, wenhuaCampusBg, projectImg1, projectImg2];
const siteSlides = [
  { img: wenhuaBannerImg, title: '文华学院 · 博学楼智慧教室及报告厅声学升级工程' },
  { img: wenhuaCampusBg, title: '文华学院 · 红枫大道周边与文盛苑学生公寓焕新改造' },
  { img: projectImg1, title: '文华学院 · 文博楼（图书馆）消防与暖通空调系统改造' }
];
const activeSlideIdx = ref(0);
function prevSlide() {
  activeSlideIdx.value = (activeSlideIdx.value - 1 + siteSlides.length) % siteSlides.length;
}
function nextSlide() {
  activeSlideIdx.value = (activeSlideIdx.value + 1) % siteSlides.length;
}

const scopedProjects = computed(() =>
  projectStore.currentProjectId
    ? fgStore.projects.filter(p => p.id === projectStore.currentProjectId)
    : fgStore.projects
);

const scopedContracts = computed(() =>
  projectStore.currentProjectId
    ? fgStore.contracts.filter(c => c.projectId === projectStore.currentProjectId)
    : fgStore.contracts
);

const summary = computed(() => {
  const budget = scopedProjects.value.reduce((s, p) => s + p.budgetAmount, 0);
  const contracted = scopedContracts.value
    .filter(c => c.status !== 'DRAFT')
    .reduce((s, c) => s + c.currentAmount, 0);
  const paid = scopedContracts.value.reduce((s, c) => s + c.paidAmount, 0);
  const frozen = scopedContracts.value.reduce((s, c) => s + c.frozenAmount, 0);
  return { budget, contracted, paid, frozen };
});

/* ===== 通知公告 ===== */
const noticeVisible = ref(false);
const activeNotice = ref<(typeof fgStore.notices)[number] | null>(null);
function openNotice(item: (typeof fgStore.notices)[number]) {
  activeNotice.value = item;
  noticeVisible.value = true;
}

/* ===== 我的待办（直连真实会签待办引擎，离线时兜底显示在途付款单） ===== */
const todoTab = ref<'todo' | 'coord' | 'done'>('todo');
const liveTodos = ref<WfTaskVO[]>([]);
const liveCoords = ref<WfCoordinationVO[]>([]);
const liveDones = ref<WfTaskVO[]>([]);

interface HomeTodoRow {
  id: string;
  title: string;
  nodeName: string;
  sender: string;
  time: string;
  targetPath: string;
}

async function loadWorkflowTodo() {
  try {
    const role = authStore.activeRoleCode;
    const [todos, coords, dones] = await Promise.all([
      fetchTodoTasksApi({ role }),
      fetchPendingCoordinationsApi({ role }),
      fetchDoneTasksApi({ role })
    ]);
    liveTodos.value = todos || [];
    liveCoords.value = coords || [];
    liveDones.value = dones || [];
  } catch {
    liveTodos.value = [];
    liveCoords.value = [];
    liveDones.value = [];
  }
}

const todoRows = computed<HomeTodoRow[]>(() => {
  if (todoTab.value === 'coord') {
    return liveCoords.value.map(c => ({
      id: `coord-${c.id}`,
      title: `[待反馈] ${c.bizNo} · ${c.title}`,
      nodeName: '沟通协办',
      sender: c.requesterName,
      time: (c.createdAt || '').slice(0, 10),
      targetPath: '/todo-center'
    }));
  }
  if (todoTab.value === 'done') {
    return liveDones.value.slice(0, 8).map(t => ({
      id: `done-${t.id}`,
      title: `${t.bizNo || ''} · ${t.title || t.nodeName}`,
      nodeName: t.nodeName,
      sender: t.initiatorName || t.assigneeName || '-',
      time: (t.handledAt || t.createdAt || '').slice(0, 10),
      targetPath: '/todo-center'
    }));
  }
  if (liveTodos.value.length > 0) {
    return liveTodos.value.map(t => ({
      id: `todo-${t.id}`,
      title: `${t.bizNo || ''} · ${t.title || t.nodeName}`,
      nodeName: t.status === 'COMMUNICATING' ? `${t.nodeName}(沟通中)` : t.nodeName,
      sender: t.initiatorName || '-',
      time: (t.createdAt || '').slice(0, 10),
      targetPath: '/todo-center'
    }));
  }
  return fgStore.payments
    .filter(p => p.status === 'PENDING')
    .map(p => ({
      id: `pay-${p.id}`,
      title: `${p.paymentNo} - ${p.title}`,
      nodeName: '待审批',
      sender: p.applicant,
      time: p.applyDate,
      targetPath: '/todo-center'
    }));
});

const todoColumns: DataTableColumns<HomeTodoRow> = [
  { title: '序号', key: 'idx', width: 52, align: 'center', render: (_r, i) => i + 1 },
  {
    title: '任务名称',
    key: 'title',
    ellipsis: { tooltip: true },
    render(row) {
      return h(
        'a',
        {
          style: { color: '#2563eb', cursor: 'pointer' },
          onClick: () => router.push(row.targetPath)
        },
        row.title
      );
    }
  },
  { title: '当前环节', key: 'nodeName', width: 130, ellipsis: { tooltip: true } },
  {
    title: '发起人',
    key: 'sender',
    width: 112,
    align: 'center',
    render: row => renderUserAvatarCell(row.sender.replace(/（.*?）/g, ''))
  },
  { title: '时间', key: 'time', width: 98, align: 'center' }
];

/* ===== 常用功能（覆盖 6 大核心模块） ===== */
const quickFunctions = [
  { name: '待办中心', icon: 'mdi:checkbox-marked-circle-outline', path: '/todo-center' },
  { name: '修缮与立项', icon: 'mdi:wrench-clock-outline', path: '/project-manage/repair' },
  { name: '项目看板', icon: 'mdi:view-dashboard-outline', path: '/project-manage/board' },
  { name: '合同会签', icon: 'mdi:file-document-edit-outline', path: '/contract/list' },
  { name: '施工过程', icon: 'mdi:hard-hat', path: '/construction' },
  { name: '资金支付', icon: 'mdi:credit-card-check-outline', path: '/pay/contract-pay' },
  { name: '经费台账', icon: 'mdi:wallet-outline', path: '/pay/budget-ledger' },
  { name: '工程结算', icon: 'mdi:calculator-variant-outline', path: '/pay/settlement' }
];

/* ===== 合同执行一览 ===== */
const contractColumns: DataTableColumns<DemoContract> = [
  { title: '序号', key: 'idx', width: 56, align: 'center', render: (_r, i) => i + 1 },
  { title: '合同编号', key: 'contractNo', width: 120 },
  { title: '合同名称', key: 'contractName', minWidth: 180, ellipsis: { tooltip: true } },
  {
    title: '乙方单位',
    key: 'counterpartyId',
    minWidth: 150,
    ellipsis: { tooltip: true },
    render: r => fgStore.getCounterpartyName(r.counterpartyId)
  },
  { title: '合同现价(元)', key: 'currentAmount', width: 130, align: 'right', render: r => formatYuan(r.currentAmount) },
  { title: '已付金额(元)', key: 'paidAmount', width: 125, align: 'right', render: r => formatYuan(r.paidAmount) },
  { title: '冻结金额(元)', key: 'frozenAmount', width: 120, align: 'right', render: r => formatYuan(r.frozenAmount) }
];

watch(
  () => authStore.activeRoleCode,
  () => {
    void loadWorkflowTodo();
  }
);

onMounted(async () => {
  await fgStore.syncFromBackend();
  await loadWorkflowTodo();
});
</script>

<template>
  <div class="home-workbench">
    <!-- 第一行：通知公告 | 我的待办 | 校园设施实景与资金概览 -->
    <JpmCard :bordered="false" size="small" class="wb-card top-card">
      <template #header>
        <div class="wb-head">
          <span class="wb-title">通知公告</span>
          <span class="wb-more" @click="router.push('/flow-manage')">流程监控 ›</span>
        </div>
      </template>
      <div class="notice-list">
        <div v-for="item in fgStore.notices" :key="item.id" class="notice-row" @click="openNotice(item)">
          <span class="notice-title">{{ item.title }}</span>
          <span class="notice-meta">
            <span v-if="item.topFlag" class="top-tag">置顶</span>
            <span class="notice-date">{{ item.date }}</span>
          </span>
        </div>
      </div>
    </JpmCard>

    <JpmCard :bordered="false" size="small" class="wb-card top-card">
      <template #header>
        <div class="wb-head">
          <span class="wb-title">我的待办（{{ authStore.userInfo.userName.replace(/（.*?）/g, '') }}）</span>
          <span class="wb-more" @click="router.push('/todo-center')">进入待办中心 ›</span>
        </div>
      </template>
      <JpmTabs v-model:value="todoTab" type="line" size="small" class="mb-8px">
        <JpmTabPane name="todo" :tab="`待办流程（${liveTodos.length}）`" />
        <JpmTabPane name="coord" :tab="`待反馈（${liveCoords.length}）`" />
        <JpmTabPane name="done" :tab="`已办流程（${liveDones.length}）`" />
      </JpmTabs>
      <NDataTable :columns="todoColumns" :data="todoRows" :bordered="false" size="small" :max-height="220" />
    </JpmCard>

    <JpmCard :bordered="false" size="small" class="wb-card top-card">
      <template #header>
        <div class="wb-head">
          <span class="wb-title">校园改造实景与资金概览</span>
          <span class="wb-more" @click="router.push('/pay/budget-ledger')">经费台账 ›</span>
        </div>
      </template>
      <div class="site-photo-box">
        <img :src="siteSlides[activeSlideIdx].img" alt="校园改造实景" class="site-photo-img" />
        <div class="site-photo-bar">
          <span class="truncate">{{ siteSlides[activeSlideIdx].title }}</span>
          <div class="flex items-center gap-6px flex-shrink-0">
            <button type="button" class="slide-arrow" @click="prevSlide">‹</button>
            <button type="button" class="slide-arrow" @click="nextSlide">›</button>
          </div>
        </div>
      </div>
      <div class="mini-kpi-row">
        <div><span class="mk-lbl">概算</span><strong>{{ formatWan(summary.budget) }}万</strong></div>
        <div><span class="mk-lbl">签约</span><strong class="text-#2563eb">{{ formatWan(summary.contracted) }}万</strong></div>
        <div><span class="mk-lbl">实付</span><strong>{{ formatWan(summary.paid) }}万</strong></div>
        <div><span class="mk-lbl">冻结</span><strong>{{ formatWan(summary.frozen) }}万</strong></div>
      </div>
    </JpmCard>

    <!-- 第二行左侧两栏：常用功能 + 合同执行一览 -->
    <div class="stack-col">
      <JpmCard :bordered="false" size="small" class="wb-card">
        <template #header>
          <div class="wb-head">
            <span class="wb-title">常用功能</span>
            <span class="wb-more text-#2563eb" @click="router.push('/project-manage/board')">项目看板</span>
          </div>
        </template>
        <div class="quick-grid">
          <div v-for="fn in quickFunctions" :key="fn.path" class="quick-item" @click="router.push(fn.path)">
            <div class="quick-icon">
              <SvgIcon :icon="fn.icon" class="text-20px text-#8b1622" />
            </div>
            <span class="quick-label">{{ fn.name }}</span>
          </div>
        </div>
      </JpmCard>

      <JpmCard :bordered="false" size="small" class="wb-card flex-1">
        <template #header>
          <div class="wb-head">
            <span class="wb-title">合同执行一览</span>
            <span class="wb-more" @click="router.push('/contract/list')">查看全部 ›</span>
          </div>
        </template>
        <NDataTable :columns="contractColumns" :data="scopedContracts" :bordered="true" :single-line="false" size="small" :scroll-x="860" />
      </JpmCard>
    </div>

    <!-- 第二行右侧：项目进度 -->
    <JpmCard :bordered="false" size="small" class="wb-card">
      <template #header>
        <div class="wb-head">
          <span class="wb-title">校园改造项目进度</span>
          <span class="wb-more" @click="router.push('/project-manage/board')">项目看板 ›</span>
        </div>
      </template>
      <div class="proj-list">
        <div
          v-for="(proj, idx) in scopedProjects"
          :key="proj.id"
          class="proj-item cursor-pointer"
          @click="router.push('/project-manage/board')"
        >
          <img :src="PROJECT_THUMBS[idx % PROJECT_THUMBS.length]" alt="项目缩略图" class="proj-thumb" />
          <div class="proj-body">
            <div class="proj-top">
              <span class="proj-name">{{ proj.projectName }}</span>
              <span class="proj-amt">{{ formatYuan(proj.contractedAmount) }}</span>
            </div>
            <div class="proj-bar-row">
              <span class="proj-tag">在建</span>
              <div class="proj-track">
                <div
                  class="proj-fill"
                  :style="{
                    width: `${proj.budgetAmount > 0 ? Math.min(100, Math.round((proj.contractedAmount / proj.budgetAmount) * 100)) : 0}%`
                  }"
                />
              </div>
              <span class="proj-pct">
                {{ proj.budgetAmount > 0 ? ((proj.contractedAmount / proj.budgetAmount) * 100).toFixed(2) : '0.00' }}%
              </span>
            </div>
          </div>
        </div>
      </div>
    </JpmCard>

    <JpmModal v-model:show="noticeVisible" preset="card" :title="activeNotice?.title || '通知公告'" class="w-540px">
      <p class="text-13.5px leading-relaxed text-#374151">{{ activeNotice?.content }}</p>
      <div class="mt-12px text-right text-12px text-#9ca3af">发布日期：2026-{{ activeNotice?.date }}</div>
    </JpmModal>
  </div>
</template>

<style scoped>
.home-workbench {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.85fr) minmax(320px, 1fr);
  gap: 14px;
  align-items: stretch;
}
.stack-col {
  grid-column: 1 / 3;
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}
.wb-card {
  border-radius: 8px;
}
.top-card {
  min-height: 336px;
}
.wb-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}
.wb-title {
  font-size: 15px;
  font-weight: 700;
  color: #1f2937;
}
.wb-more {
  font-size: 12.5px;
  color: #6b7280;
  cursor: pointer;
}
.wb-more:hover {
  color: #8b1622;
}
.notice-list {
  display: flex;
  flex-direction: column;
}
.notice-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 4px;
  border-bottom: 1px solid #f2f4f7;
  cursor: pointer;
}
.notice-row:last-child {
  border-bottom: none;
}
.notice-row:hover .notice-title {
  color: #8b1622;
}
.notice-title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notice-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.top-tag {
  font-size: 11px;
  color: #991b24;
  background: #fef2f2;
  border: 1px solid #fecaca;
  padding: 0 5px;
  border-radius: 3px;
  line-height: 18px;
}
.notice-date {
  font-size: 12px;
  color: #999;
  width: 38px;
  text-align: right;
}
.site-photo-box {
  position: relative;
  height: 188px;
  border-radius: 6px;
  overflow: hidden;
  background: #111827;
  margin-bottom: 12px;
}
.site-photo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.site-photo-bar {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 8px 10px;
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.72));
  color: #fff;
  font-size: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.slide-arrow {
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
  cursor: pointer;
  line-height: 1;
  font-size: 14px;
}
.slide-arrow:hover {
  background: rgba(255, 255, 255, 0.4);
}
.mini-kpi-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 6px;
  background: #f8f9fb;
  border-radius: 6px;
  padding: 10px 8px;
  text-align: center;
  font-size: 12px;
}
.mk-lbl {
  display: block;
  color: #6b7280;
  font-size: 11px;
  margin-bottom: 2px;
}
.quick-grid {
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 8px;
  padding: 6px 0;
}
.quick-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  cursor: pointer;
}
.quick-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  background: #fdf2f2;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.15s ease;
}
.quick-item:hover .quick-icon {
  transform: translateY(-2px);
}
.quick-label {
  font-size: 12px;
  color: #333;
  white-space: nowrap;
}
.proj-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.proj-item {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #fafafa;
  border-radius: 6px;
  padding: 10px;
  transition: background-color 0.15s ease;
}
.proj-item:hover {
  background: #f3f4f6;
}
.proj-thumb {
  width: 74px;
  height: 50px;
  border-radius: 4px;
  object-fit: cover;
  flex-shrink: 0;
  background: #e5e7eb;
}
.proj-body {
  flex: 1;
  min-width: 0;
}
.proj-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  font-size: 13px;
}
.proj-name {
  font-weight: 600;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.proj-amt {
  font-size: 12px;
  color: #666;
  margin-left: 8px;
  flex-shrink: 0;
}
.proj-bar-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.proj-tag {
  font-size: 11px;
  color: #991b24;
  background: #fef2f2;
  padding: 1px 6px;
  border-radius: 3px;
}
.proj-track {
  flex: 1;
  height: 5px;
  background: #e8e8e8;
  border-radius: 3px;
  overflow: hidden;
}
.proj-fill {
  height: 100%;
  background: #991b24;
  border-radius: 3px;
}
.proj-pct {
  font-size: 12px;
  color: #4b5563;
  min-width: 48px;
  text-align: right;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f8f9fb;
  color: #374151;
  font-weight: 600;
}
@media (max-width: 1200px) {
  .home-workbench {
    grid-template-columns: 1fr;
  }
  .stack-col {
    grid-column: auto;
  }
  .quick-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
</style>

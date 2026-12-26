<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import type { PaginationProps } from 'naive-ui';
import dayjs from 'dayjs';
import {
  closeAcceptanceHazardApi,
  createAcceptanceApi,
  createSiteEntryApi,
  createSitePermitApi,
  fetchAcceptancesApi,
  fetchRepairsApi,
  type RepairReportVO,
  fetchSiteEntriesApi,
  fetchSitePermitsApi,
  fetchWfInstanceByBizApi,
  fetchWfInstanceDetailApi,
  type CompletionAcceptanceVO,
  type SiteEntryVO,
  type SitePermitVO,
  type SiteWorkerItem,
  type WfInstanceDetailVO
} from '@/service/api/campus';
import WorkflowProgressBar from '@/components/campus/WorkflowProgressBar.vue';
import CountersignPrintModal from '@/components/campus/CountersignPrintModal.vue';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { useAuthStore } from '@/store/modules/auth';
import { $jpm } from '@/components/jpmUi';
import { formatDate, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'construction' });

const fgStore = useFundGuardStore();
const projectStore = useProjectStore();
const authStore = useAuthStore();

const activeTab = ref('entries');
const isAdmin = computed(() => authStore.activeRoleCode === 'ADMIN');

const STATUS_MAP: Record<string, { label: string; color: string }> = {
  DRAFT: { label: '草稿', color: '#909399' },
  PENDING: { label: '审批中', color: '#2b85f5' },
  RUNNING: { label: '会签中', color: '#2b85f5' },
  APPROVED: { label: '已通过', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  RETURNED: { label: '已退回', color: '#d97706' }
};

const PERMIT_TYPE_LABELS: Record<string, string> = {
  START_WORK: '开工报审',
  HOT_WORK: '动火作业',
  TEMP_POWER_WATER: '临水临电'
};

const PERMIT_TYPE_OPTIONS = [
  { label: '开工报审', value: 'START_WORK' },
  { label: '动火作业', value: 'HOT_WORK' },
  { label: '临水临电', value: 'TEMP_POWER_WATER' }
];

const HAZARD_LEVEL_OPTIONS = [
  { label: '一般风险', value: '低风险' },
  { label: '中等风险', value: '中风险' },
  { label: '高危作业', value: '高风险' }
];

const CONCLUSION_MAP: Record<string, { label: string; color: string }> = {
  PENDING: { label: '待定', color: '#909399' },
  PASS: { label: '验收通过', color: '#16a34a' },
  RECTIFY: { label: '限期整改', color: '#d97706' }
};

const CONCLUSION_OPTIONS = [
  { label: '待定', value: 'PENDING' },
  { label: '验收通过', value: 'PASS' },
  { label: '限期整改', value: 'RECTIFY' }
];

function renderStatusText(status: string) {
  const st = STATUS_MAP[status] || { label: status, color: '#606266' };
  return h('span', { style: { color: st.color, fontSize: '13px', fontWeight: 500 } }, st.label);
}

function maskIdCard(idCard: string, showRaw: boolean) {
  if (!idCard) return '-';
  if (showRaw) return idCard;
  if (idCard.length <= 8) return `${idCard.slice(0, 2)}****${idCard.slice(-2)}`;
  return `${idCard.slice(0, 4)}**********${idCard.slice(-4)}`;
}

function makePagination(): PaginationProps {
  return reactive({
    page: 1,
    pageSize: 10,
    showSizePicker: true,
    pageSizes: [10, 20, 50],
    prefix: (info: { itemCount?: number }) => `共有 ${info.itemCount ?? 0} 条数据`
  }) as PaginationProps;
}

const entryPagination = makePagination();
const permitPagination = makePagination();
const acceptancePagination = makePagination();

const projectOptions = computed(() =>
  fgStore.projects.map(p => ({ label: `${p.projectName} (${p.projectCode})`, value: p.id }))
);

function getContractOptionsByProject(projectId: number | null) {
  const list = projectId ? fgStore.contracts.filter(c => c.projectId === projectId) : fgStore.contracts;
  return list.map(c => ({ label: `${c.contractName} (${c.contractNo})`, value: c.id }));
}

/* ==================== 会签进度抽屉 & 会签单打印 ==================== */
const wfDrawerVisible = ref(false);
const wfPrintVisible = ref(false);
const wfDetail = ref<WfInstanceDetailVO | null>(null);
const wfLoading = ref(false);

async function loadWfDetail(wfInstanceId: number | null, bizType: string, bizId: number) {
  wfLoading.value = true;
  wfDetail.value = null;
  try {
    if (wfInstanceId) {
      wfDetail.value = await fetchWfInstanceDetailApi(wfInstanceId);
    } else {
      wfDetail.value = await fetchWfInstanceByBizApi(bizType, bizId);
    }
    if (!wfDetail.value) {
      $jpm.$message.info('当前单据尚未关联会签流程');
    }
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取会签进度失败');
  } finally {
    wfLoading.value = false;
  }
}

async function openWfProgress(wfInstanceId: number | null, bizType: string, bizId: number) {
  wfDrawerVisible.value = true;
  await loadWfDetail(wfInstanceId, bizType, bizId);
}

async function openWfPrint(wfInstanceId: number | null, bizType: string, bizId: number) {
  await loadWfDetail(wfInstanceId, bizType, bizId);
  if (wfDetail.value) {
    wfPrintVisible.value = true;
  }
}

/* ==================== Tab 1: 入校审批 ==================== */
const entriesLoading = ref(false);
const entries = ref<SiteEntryVO[]>([]);
const entrySearch = reactive({ keyword: '', status: null as string | null });

async function loadEntries() {
  entriesLoading.value = true;
  try {
    entries.value = (await fetchSiteEntriesApi()) || [];
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载入校审批列表失败');
  } finally {
    entriesLoading.value = false;
  }
}

const filteredEntries = computed(() =>
  entries.value.filter(item => {
    if (projectStore.currentProjectId && item.projectId !== projectStore.currentProjectId) return false;
    if (entrySearch.status && item.status !== entrySearch.status) return false;
    const kw = entrySearch.keyword.trim().toLowerCase();
    if (
      kw &&
      !item.applyNo.toLowerCase().includes(kw) &&
      !item.contractorName.toLowerCase().includes(kw) &&
      !item.workLocation.toLowerCase().includes(kw) &&
      !item.siteLeader.toLowerCase().includes(kw)
    ) {
      return false;
    }
    return true;
  })
);

/* 入校详情抽屉（含身份证脱敏开关） */
const entryDetailVisible = ref(false);
const activeEntry = ref<SiteEntryVO | null>(null);
const showRawIdCard = ref(false);

function openEntryDetail(row: SiteEntryVO) {
  activeEntry.value = row;
  showRawIdCard.value = false;
  entryDetailVisible.value = true;
}

const rawWorkers = ref<SiteWorkerItem[]>([]);
watch([showRawIdCard, isAdmin, entryDetailVisible, activeEntry], async ([show, admin, visible, entry], _, onCleanup) => {
  rawWorkers.value = [];
  let current = true;
  onCleanup(() => { current = false; });
  if (!show || !admin || !visible || !entry) return;
  try {
    const [record] = await fetchSiteEntriesApi({ entryId: entry.id, unmask: true });
    if (current && record?.id === entry.id) rawWorkers.value = record.workers;
  } catch (err: any) {
    if (current) {
      showRawIdCard.value = false;
      $jpm.$message.error(err?.message || '人员证件读取失败');
    }
  }
});
const workerDetailColumns = computed(() => [
  { title: '姓名', key: 'name', width: 90, align: 'center' as const },
  { title: '性别', key: 'gender', width: 62, align: 'center' as const },
  { title: '工种', key: 'trade', width: 100, align: 'center' as const },
  { title: '联系电话', key: 'phone', width: 125, align: 'center' as const },
  { title: '车牌号', key: 'plateNo', width: 110, align: 'center' as const, render: (r: SiteWorkerItem) => r.plateNo || '-' },
  {
    title: '身份证号',
    key: 'idCard',
    minWidth: 165,
    align: 'center' as const,
    render: (r: SiteWorkerItem) => maskIdCard(r.idCard, isAdmin.value && showRawIdCard.value)
  }
]);

/* 新增入校申请弹窗 */
const createEntryVisible = ref(false);
const createEntrySubmitting = ref(false);
const entryForm = reactive({
  projectId: null as number | null,
  contractId: null as number | null,
  contractorName: '',
  siteLeader: '',
  leaderPhone: '',
  workLocation: '',
  planPeriod: '',
  workSummary: '',
  workers: [
    { name: '', gender: '男', idCard: '', trade: '普工', phone: '', plateNo: '' }
  ] as SiteWorkerItem[]
});

function openCreateEntryModal() {
  const defaultProj = projectStore.currentProjectId || fgStore.projects[0]?.id || null;
  entryForm.projectId = defaultProj;
  const matchingContracts = getContractOptionsByProject(defaultProj);
  entryForm.contractId = matchingContracts[0]?.value ?? null;
  const contractObj = fgStore.contracts.find(c => c.id === entryForm.contractId);
  entryForm.contractorName = contractObj ? fgStore.getCounterpartyName(contractObj.counterpartyId) : '';
  entryForm.siteLeader = '';
  entryForm.leaderPhone = '';
  entryForm.workLocation = '';
  entryForm.planPeriod = `${dayjs().format('YYYY-MM-DD')} 至 ${dayjs().add(30, 'day').format('YYYY-MM-DD')}`;
  entryForm.workSummary = '';
  entryForm.workers = [{ name: '', gender: '男', idCard: '', trade: '水电工', phone: '', plateNo: '' }];
  createEntryVisible.value = true;
}

function onEntryProjectChange(val: number | null) {
  const opts = getContractOptionsByProject(val);
  entryForm.contractId = opts[0]?.value ?? null;
  onEntryContractChange(entryForm.contractId);
}

function onEntryContractChange(val: number | null) {
  const c = fgStore.contracts.find(item => item.id === val);
  if (c) {
    entryForm.contractorName = fgStore.getCounterpartyName(c.counterpartyId);
  }
}

function addWorkerRow() {
  entryForm.workers.push({ name: '', gender: '男', idCard: '', trade: '', phone: '', plateNo: '' });
}

function removeWorkerRow(index: number) {
  if (entryForm.workers.length <= 1) {
    $jpm.$message.warning('至少保留一名进场施工人员信息');
    return;
  }
  entryForm.workers.splice(index, 1);
}

async function handleCreateEntrySubmit() {
  if (!entryForm.projectId || !entryForm.contractId || !entryForm.contractorName.trim() || !entryForm.siteLeader.trim() || !entryForm.workLocation.trim()) {
    $jpm.$message.warning('请完善项目、合同、施工单位、负责人及施工地点');
    return;
  }
  const validWorkers = entryForm.workers.filter(w => w.name.trim() && w.idCard.trim());
  if (validWorkers.length === 0) {
    $jpm.$message.warning('请至少填写一名进场人员的姓名与身份证号');
    return;
  }
  createEntrySubmitting.value = true;
  try {
    await createSiteEntryApi({
      projectId: entryForm.projectId,
      contractId: entryForm.contractId,
      contractorName: entryForm.contractorName.trim(),
      siteLeader: entryForm.siteLeader.trim(),
      leaderPhone: entryForm.leaderPhone.trim(),
      workLocation: entryForm.workLocation.trim(),
      planPeriod: entryForm.planPeriod.trim(),
      workSummary: entryForm.workSummary.trim(),
      workers: validWorkers
    });
    $jpm.$message.success('入校申请已提交，已自动发起审批会签');
    createEntryVisible.value = false;
    await loadEntries();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '提交入校申请失败');
  } finally {
    createEntrySubmitting.value = false;
  }
}

const entryColumns = useDraggableColumns<SiteEntryVO>('construction_entries', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '申请单号', key: 'applyNo', width: 145, align: 'center' },
  {
    title: '项目 / 合同',
    key: 'projectName',
    minWidth: 200,
    ellipsis: { tooltip: true },
    render: r => `${r.projectName || fgStore.getProjectName(r.projectId)} / ${r.contractNo || '-'}`
  },
  { title: '施工单位', key: 'contractorName', minWidth: 170, ellipsis: { tooltip: true } },
  { title: '现场负责人', key: 'siteLeader', width: 105, align: 'center', render: r => renderUserAvatarCell(r.siteLeader) },
  { title: '施工地点', key: 'workLocation', minWidth: 150, ellipsis: { tooltip: true } },
  { title: '计划周期', key: 'planPeriod', width: 165, align: 'center' },
  { title: '报备人数', key: 'workers', width: 88, align: 'center', render: r => `${r.workers?.length || 0} 人` },
  { title: '状态', key: 'status', width: 90, align: 'center', render: r => renderStatusText(r.status) },
  {
    title: '操作',
    key: 'actions',
    width: 195,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openEntryDetail(row) }, '详情'),
        h(
          'a',
          { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openWfProgress(row.wfInstanceId, 'SITE_ENTRY', row.id) },
          '会签进度'
        ),
        h(
          'a',
          { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openWfPrint(row.wfInstanceId, 'SITE_ENTRY', row.id) },
          '会签单'
        )
      ]);
    }
  }
]);

/* ==================== Tab 2: 开工与作业许可 ==================== */
const permitsLoading = ref(false);
const permits = ref<SitePermitVO[]>([]);
const permitSearch = reactive({ permitType: null as string | null, keyword: '' });

async function loadPermits() {
  permitsLoading.value = true;
  try {
    permits.value = (await fetchSitePermitsApi()) || [];
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载作业许可列表失败');
  } finally {
    permitsLoading.value = false;
  }
}

const filteredPermits = computed(() =>
  permits.value.filter(item => {
    if (projectStore.currentProjectId && item.projectId !== projectStore.currentProjectId) return false;
    if (permitSearch.permitType && item.permitType !== permitSearch.permitType) return false;
    const kw = permitSearch.keyword.trim().toLowerCase();
    if (
      kw &&
      !item.permitNo.toLowerCase().includes(kw) &&
      !item.applyUnit.toLowerCase().includes(kw) &&
      !item.location.toLowerCase().includes(kw) &&
      !item.content.toLowerCase().includes(kw)
    ) {
      return false;
    }
    return true;
  })
);

const createPermitVisible = ref(false);
const createPermitSubmitting = ref(false);
const permitForm = reactive({
  permitType: 'START_WORK' as 'START_WORK' | 'HOT_WORK' | 'TEMP_POWER_WATER',
  projectId: null as number | null,
  contractId: null as number | null,
  applyUnit: '',
  location: '',
  hazardLevel: '中风险',
  planStart: dayjs().format('YYYY-MM-DD') as string | null,
  planEnd: dayjs().add(7, 'day').format('YYYY-MM-DD') as string | null,
  leaderName: '',
  leaderPhone: '',
  content: ''
});

function openCreatePermitModal() {
  const defaultProj = projectStore.currentProjectId || fgStore.projects[0]?.id || null;
  permitForm.permitType = 'START_WORK';
  permitForm.projectId = defaultProj;
  const opts = getContractOptionsByProject(defaultProj);
  permitForm.contractId = opts[0]?.value ?? null;
  const c = fgStore.contracts.find(item => item.id === permitForm.contractId);
  permitForm.applyUnit = c ? fgStore.getCounterpartyName(c.counterpartyId) : '';
  permitForm.location = '';
  permitForm.hazardLevel = '中风险';
  permitForm.planStart = dayjs().format('YYYY-MM-DD');
  permitForm.planEnd = dayjs().add(7, 'day').format('YYYY-MM-DD');
  permitForm.leaderName = '';
  permitForm.leaderPhone = '';
  permitForm.content = '';
  createPermitVisible.value = true;
}

function onPermitProjectChange(val: number | null) {
  const opts = getContractOptionsByProject(val);
  permitForm.contractId = opts[0]?.value ?? null;
  const c = fgStore.contracts.find(item => item.id === permitForm.contractId);
  if (c) permitForm.applyUnit = fgStore.getCounterpartyName(c.counterpartyId);
}

async function handleCreatePermitSubmit() {
  if (!permitForm.projectId || !permitForm.contractId || !permitForm.applyUnit.trim() || !permitForm.location.trim() || !permitForm.planStart || !permitForm.content.trim()) {
    $jpm.$message.warning('请完整填写作业许可申请信息');
    return;
  }
  createPermitSubmitting.value = true;
  try {
    await createSitePermitApi({
      projectId: permitForm.projectId,
      contractId: permitForm.contractId,
      permitType: permitForm.permitType,
      applyUnit: permitForm.applyUnit.trim(),
      location: permitForm.location.trim(),
      hazardLevel: permitForm.hazardLevel,
      planStart: permitForm.planStart,
      planEnd: permitForm.planEnd || undefined,
      leaderName: permitForm.leaderName.trim(),
      leaderPhone: permitForm.leaderPhone.trim(),
      content: permitForm.content.trim()
    });
    $jpm.$message.success('作业许可申请已提交，已自动发起审批会签');
    createPermitVisible.value = false;
    await loadPermits();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '提交作业许可失败');
  } finally {
    createPermitSubmitting.value = false;
  }
}

const permitColumns = useDraggableColumns<SitePermitVO>('construction_permits', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '许可单号', key: 'permitNo', width: 145, align: 'center' },
  {
    title: '许可类型',
    key: 'permitType',
    width: 105,
    align: 'center',
    render: r => PERMIT_TYPE_LABELS[r.permitType] || r.permitType
  },
  {
    title: '项目 / 合同',
    key: 'projectName',
    minWidth: 190,
    ellipsis: { tooltip: true },
    render: r => `${r.projectName || fgStore.getProjectName(r.projectId)} / ${r.contractNo || '-'}`
  },
  { title: '申请单位', key: 'applyUnit', minWidth: 165, ellipsis: { tooltip: true } },
  { title: '作业地点', key: 'location', minWidth: 145, ellipsis: { tooltip: true } },
  { title: '风险等级', key: 'hazardLevel', width: 92, align: 'center', render: r => r.hazardLevel || '-' },
  {
    title: '计划起止时间',
    key: 'planStart',
    width: 175,
    align: 'center',
    render: r => `${formatDate(r.planStart)} ~ ${formatDate(r.planEnd) || '-'}`
  },
  { title: '现场负责人', key: 'leaderName', width: 105, align: 'center', render: r => renderUserAvatarCell(r.leaderName) },
  { title: '状态', key: 'status', width: 90, align: 'center', render: r => renderStatusText(r.status) },
  {
    title: '操作',
    key: 'actions',
    width: 145,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h(
          'a',
          { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openWfProgress(row.wfInstanceId, 'SITE_PERMIT', row.id) },
          '会签进度'
        ),
        h(
          'a',
          { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openWfPrint(row.wfInstanceId, 'SITE_PERMIT', row.id) },
          '会签单'
        )
      ]);
    }
  }
]);

/* ==================== Tab 3: 竣工验收与整改销项 ==================== */
const acceptancesLoading = ref(false);
const acceptances = ref<CompletionAcceptanceVO[]>([]);
const acceptanceSearch = reactive({ conclusion: null as string | null, keyword: '' });

async function loadAcceptances() {
  acceptancesLoading.value = true;
  try {
    acceptances.value = (await fetchAcceptancesApi()) || [];
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载竣工验收列表失败');
  } finally {
    acceptancesLoading.value = false;
  }
}

const filteredAcceptances = computed(() =>
  acceptances.value.filter(item => {
    if (projectStore.currentProjectId && item.projectId !== projectStore.currentProjectId) return false;
    if (acceptanceSearch.conclusion && item.conclusion !== acceptanceSearch.conclusion) return false;
    const kw = acceptanceSearch.keyword.trim().toLowerCase();
    if (
      kw &&
      !item.acceptanceNo.toLowerCase().includes(kw) &&
      !(item.projectName || '').toLowerCase().includes(kw) &&
      !(item.contractName || '').toLowerCase().includes(kw) &&
      !item.scopeSummary.toLowerCase().includes(kw)
    ) {
      return false;
    }
    return true;
  })
);

const createAccVisible = ref(false);
const createAccSubmitting = ref(false);
const repairs = ref<RepairReportVO[]>([]);
const accForm = reactive({
  repairId: null as number | null,
  projectId: null as number | null,
  contractId: null as number | null,
  acceptanceDate: dayjs().format('YYYY-MM-DD') as string | null,
  scopeSummary: '',
  rectifications: ''
});

const repairOptions = computed(() => repairs.value
  .filter(r => r.linkedProjectId === accForm.projectId && r.status === 'IN_PROGRESS')
  .map(r => ({ label: `${r.reportNo} · ${r.title}`, value: r.id })));

async function openCreateAccModal() {
  accForm.repairId = null;
  repairs.value = [];
  try {
    repairs.value = await fetchRepairsApi({ status: 'IN_PROGRESS' });
  } catch (err: any) {
    $jpm.$message.warning(err?.message || '关联修缮单加载失败');
  }
  const defaultProj = projectStore.currentProjectId || fgStore.projects[0]?.id || null;
  accForm.projectId = defaultProj;
  const opts = getContractOptionsByProject(defaultProj);
  accForm.contractId = opts[0]?.value ?? null;
  accForm.acceptanceDate = dayjs().format('YYYY-MM-DD');
  accForm.scopeSummary = '';
  accForm.rectifications = '';
  createAccVisible.value = true;
}

function onAccProjectChange(val: number | null) {
  accForm.repairId = null;
  const opts = getContractOptionsByProject(val);
  accForm.contractId = opts[0]?.value ?? null;
}

async function handleCreateAccSubmit() {
  if (!accForm.projectId || !accForm.contractId || !accForm.acceptanceDate || !accForm.scopeSummary.trim()) {
    $jpm.$message.warning('请完整填写项目、合同、验收日期与验收范围');
    return;
  }
  createAccSubmitting.value = true;
  try {
    await createAcceptanceApi({
      projectId: accForm.projectId,
      contractId: accForm.contractId,
      repairId: accForm.repairId,
      acceptanceDate: accForm.acceptanceDate,
      scopeSummary: accForm.scopeSummary.trim(),
      rectifications: accForm.rectifications.trim() || undefined
    });
    $jpm.$message.success('竣工联合验收已发起，已自动触发三方并行会签');
    createAccVisible.value = false;
    await loadAcceptances();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '发起联合验收失败');
  } finally {
    createAccSubmitting.value = false;
  }
}

function handleCloseHazard(row: CompletionAcceptanceVO) {
  $jpm.$dialog.info({
    title: '确认隐患销项',
    content: `确认验收单 ${row.acceptanceNo} 的全部整改项与现场隐患已完成复查销项？`,
    positiveText: '确认销项',
    negativeText: '取消',
    async onPositiveClick() {
      try {
        await closeAcceptanceHazardApi(row.id);
        $jpm.$message.success('已完成隐患销项闭环');
        await loadAcceptances();
      } catch (err: any) {
        $jpm.$message.error(err?.message || '隐患销项操作失败');
      }
    }
  });
}

const acceptanceColumns = useDraggableColumns<CompletionAcceptanceVO>('construction_acceptances', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '验收单号', key: 'acceptanceNo', width: 145, align: 'center' },
  {
    title: '项目 / 合同',
    key: 'projectName',
    minWidth: 200,
    ellipsis: { tooltip: true },
    render: r => `${r.projectName || fgStore.getProjectName(r.projectId)} / ${r.contractNo || '-'}`
  },
  { title: '验收日期', key: 'acceptanceDate', width: 112, align: 'center', render: r => formatDate(r.acceptanceDate) },
  { title: '验收范围', key: 'scopeSummary', minWidth: 180, ellipsis: { tooltip: true } },
  {
    title: '验收结论',
    key: 'conclusion',
    width: 95,
    align: 'center',
    render: r => {
      const c = CONCLUSION_MAP[r.conclusion] || { label: r.conclusion, color: '#606266' };
      return h('span', { style: { color: c.color, fontSize: '13px', fontWeight: 500 } }, c.label);
    }
  },
  { title: '整改项说明', key: 'rectifications', minWidth: 160, ellipsis: { tooltip: true }, render: r => r.rectifications || '无' },
  {
    title: '隐患销项',
    key: 'hazardClosed',
    width: 95,
    align: 'center',
    render: r =>
      h(
        'span',
        { style: { color: r.hazardClosed ? '#16a34a' : '#d97706', fontSize: '13px', fontWeight: 500 } },
        r.hazardClosed ? '已销项' : '未销项'
      )
  },
  { title: '审批状态', key: 'status', width: 92, align: 'center', render: r => renderStatusText(r.status) },
  {
    title: '操作',
    key: 'actions',
    width: 230,
    align: 'center',
    fixed: 'right',
    render(row) {
      const actions = [
        h(
          'a',
          {
            class: 'text-#2b85f5 cursor-pointer hover:underline',
            onClick: () => openWfProgress(row.wfInstanceId, 'COMPLETION_ACCEPTANCE', row.id)
          },
          '会签进度'
        ),
        h(
          'a',
          {
            class: 'text-#646cff cursor-pointer hover:underline',
            onClick: () => openWfPrint(row.wfInstanceId, 'COMPLETION_ACCEPTANCE', row.id)
          },
          '会签单'
        )
      ];
      if (row.status === 'APPROVED' && row.conclusion === 'PASS' && !row.hazardClosed && ['ADMIN', 'OPERATOR'].includes(authStore.activeRoleCode)) {
        actions.push(
          h(
            'a',
            { class: 'text-#16a34a font-600 cursor-pointer hover:underline', onClick: () => handleCloseHazard(row) },
            '确认隐患销项'
          )
        );
      }
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, actions);
    }
  }
]);

onMounted(async () => {
  await fgStore.syncFromBackend();
  await Promise.all([loadEntries(), loadPermits(), loadAcceptances()]);
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <JpmTabs v-model:value="activeTab" type="line" animated>
      <!-- 页签 1：入校审批 -->
      <JpmTabPane name="entries" tab="入校审批">
        <div class="filter-row">
          <div class="filter-item">
            <span class="filter-label">关键词：</span>
            <JpmInput v-model:value="entrySearch.keyword" placeholder="单号 / 施工单位 / 地点 / 负责人" clearable />
          </div>
          <div class="filter-item">
            <span class="filter-label">审批状态：</span>
            <JpmSelect
              v-model:value="entrySearch.status"
              :options="[
                { label: '审批中', value: 'PENDING' },
                { label: '已通过', value: 'APPROVED' },
                { label: '已驳回', value: 'REJECTED' }
              ]"
              placeholder="全部状态"
              clearable
              class="w-full"
            />
          </div>
        </div>

        <div class="toolbar-row">
          <JpmButton type="primary" size="small" :loading="entriesLoading" @click="loadEntries">
            <template #icon><SvgIcon icon="mdi:magnify" /></template>
            查询
          </JpmButton>
          <JpmButton size="small" @click="entrySearch.keyword = ''; entrySearch.status = null">重置</JpmButton>
          <JpmButton type="primary" size="small" @click="openCreateEntryModal">
            <template #icon><SvgIcon icon="mdi:plus" /></template>
            新增入校申请
          </JpmButton>
        </div>

        <NDataTable
          :columns="entryColumns"
          :data="filteredEntries"
          :loading="entriesLoading"
          :pagination="entryPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1400"
        />
      </JpmTabPane>

      <!-- 页签 2：开工与作业许可 -->
      <JpmTabPane name="permits" tab="开工与作业许可">
        <div class="filter-row">
          <div class="filter-item">
            <span class="filter-label">许可类型：</span>
            <JpmSelect v-model:value="permitSearch.permitType" :options="PERMIT_TYPE_OPTIONS" placeholder="全部类型" clearable class="w-full" />
          </div>
          <div class="filter-item">
            <span class="filter-label">关键词：</span>
            <JpmInput v-model:value="permitSearch.keyword" placeholder="单号 / 申请单位 / 作业地点" clearable />
          </div>
        </div>

        <div class="toolbar-row">
          <JpmButton type="primary" size="small" :loading="permitsLoading" @click="loadPermits">
            <template #icon><SvgIcon icon="mdi:magnify" /></template>
            查询
          </JpmButton>
          <JpmButton size="small" @click="permitSearch.permitType = null; permitSearch.keyword = ''">重置</JpmButton>
          <JpmButton type="primary" size="small" @click="openCreatePermitModal">
            <template #icon><SvgIcon icon="mdi:plus" /></template>
            新增作业许可
          </JpmButton>
        </div>

        <NDataTable
          :columns="permitColumns"
          :data="filteredPermits"
          :loading="permitsLoading"
          :pagination="permitPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1460"
        />
      </JpmTabPane>

      <!-- 页签 3：竣工验收与整改销项 -->
      <JpmTabPane name="acceptances" tab="竣工验收与整改销项">
        <div class="filter-row">
          <div class="filter-item">
            <span class="filter-label">验收结论：</span>
            <JpmSelect v-model:value="acceptanceSearch.conclusion" :options="CONCLUSION_OPTIONS" placeholder="全部结论" clearable class="w-full" />
          </div>
          <div class="filter-item">
            <span class="filter-label">关键词：</span>
            <JpmInput v-model:value="acceptanceSearch.keyword" placeholder="验收单号 / 项目 / 合同 / 验收范围" clearable />
          </div>
        </div>

        <div class="toolbar-row">
          <JpmButton type="primary" size="small" :loading="acceptancesLoading" @click="loadAcceptances">
            <template #icon><SvgIcon icon="mdi:magnify" /></template>
            查询
          </JpmButton>
          <JpmButton size="small" @click="acceptanceSearch.conclusion = null; acceptanceSearch.keyword = ''">重置</JpmButton>
          <JpmButton type="primary" size="small" @click="openCreateAccModal">
            <template #icon><SvgIcon icon="mdi:plus" /></template>
            发起联合验收
          </JpmButton>
        </div>

        <NDataTable
          :columns="acceptanceColumns"
          :data="filteredAcceptances"
          :loading="acceptancesLoading"
          :pagination="acceptancePagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1500"
        />
      </JpmTabPane>
    </JpmTabs>

    <!-- 入校申请详情抽屉 -->
    <JpmDrawer v-model:show="entryDetailVisible" :width="720">
      <JpmDrawerContent :title="`入校审批详情 - ${activeEntry?.applyNo || ''}`" closable>
        <div v-if="activeEntry" class="flex flex-col gap-14px">
          <JpmDescriptions :column="2" bordered size="small">
            <JpmDescriptionsItem label="所属项目">{{ activeEntry.projectName || fgStore.getProjectName(activeEntry.projectId) }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="关联合同">{{ activeEntry.contractNo || '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="施工单位">{{ activeEntry.contractorName }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="现场负责人">{{ activeEntry.siteLeader }}（{{ activeEntry.leaderPhone }}）</JpmDescriptionsItem>
            <JpmDescriptionsItem label="施工地点">{{ activeEntry.workLocation }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="计划周期">{{ activeEntry.planPeriod }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="施工摘要" :span="2">{{ activeEntry.workSummary || '-' }}</JpmDescriptionsItem>
          </JpmDescriptions>

          <div class="flex items-center justify-between">
            <span class="text-13.5px font-600 text-#303133">
              进场人员与车辆报备清单（共 {{ activeEntry.workers?.length || 0 }} 人）
            </span>
            <JpmCheckbox v-if="isAdmin" v-model:checked="showRawIdCard">
              显示身份证原文（仅管理员）
            </JpmCheckbox>
          </div>

          <NDataTable
            :columns="workerDetailColumns"
            :data="isAdmin && showRawIdCard && rawWorkers.length ? rawWorkers : activeEntry.workers || []"
            :bordered="true"
            :single-line="false"
            size="small"
          />
        </div>
      </JpmDrawerContent>
    </JpmDrawer>

    <!-- 新增入校申请弹窗 -->
    <JpmModal v-model:show="createEntryVisible" preset="card" title="新增施工入校审批申请" class="w-860px max-w-95vw">
      <JpmForm label-placement="left" :label-width="96">
        <div class="form-grid-2">
          <JpmFormItem label="所属项目">
            <JpmSelect v-model:value="entryForm.projectId" :options="projectOptions" @update:value="onEntryProjectChange" />
          </JpmFormItem>
          <JpmFormItem label="关联合同">
            <JpmSelect
              v-model:value="entryForm.contractId"
              :options="getContractOptionsByProject(entryForm.projectId)"
              @update:value="onEntryContractChange"
            />
          </JpmFormItem>
          <JpmFormItem label="施工单位">
            <JpmInput v-model:value="entryForm.contractorName" placeholder="请输入施工单位全称" />
          </JpmFormItem>
          <JpmFormItem label="施工地点">
            <JpmInput v-model:value="entryForm.workLocation" placeholder="如：行政楼三层东侧走廊" />
          </JpmFormItem>
          <JpmFormItem label="现场负责人">
            <JpmInput v-model:value="entryForm.siteLeader" placeholder="请输入负责人姓名" />
          </JpmFormItem>
          <JpmFormItem label="联系电话">
            <JpmInput v-model:value="entryForm.leaderPhone" placeholder="请输入手机号" />
          </JpmFormItem>
        </div>
        <JpmFormItem label="计划周期">
          <JpmInput v-model:value="entryForm.planPeriod" placeholder="如：2026-04-01 至 2026-04-30" />
        </JpmFormItem>
        <JpmFormItem label="施工摘要">
          <JpmInput v-model:value="entryForm.workSummary" type="textarea" :rows="2" placeholder="请简述入校施工内容及安全管理措施" />
        </JpmFormItem>
      </JpmForm>

      <div class="workers-editor">
        <div class="flex items-center justify-between mb-8px">
          <span class="text-13px font-600 text-#303133">进场人员与车辆报备（动态增删）</span>
          <JpmButton size="tiny" type="primary" secondary @click="addWorkerRow">
            <template #icon><SvgIcon icon="mdi:plus" /></template>
            添加人员
          </JpmButton>
        </div>
        <div v-for="(w, idx) in entryForm.workers" :key="idx" class="worker-row">
          <JpmInput v-model:value="w.name" size="small" placeholder="姓名" style="width: 90px" />
          <JpmSelect
            v-model:value="w.gender"
            size="small"
            :options="[{ label: '男', value: '男' }, { label: '女', value: '女' }]"
            style="width: 72px"
          />
          <JpmInput v-model:value="w.trade" size="small" placeholder="工种" style="width: 95px" />
          <JpmInput v-model:value="w.idCard" size="small" placeholder="身份证号" style="flex: 1; min-width: 160px" />
          <JpmInput v-model:value="w.phone" size="small" placeholder="联系电话" style="width: 120px" />
          <JpmInput v-model:value="w.plateNo" size="small" placeholder="车牌号(选填)" style="width: 112px" />
          <JpmButton size="tiny" type="error" quaternary @click="removeWorkerRow(idx)">删除</JpmButton>
        </div>
      </div>

      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createEntryVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createEntrySubmitting" @click="handleCreateEntrySubmit">提交并送审</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 新增作业许可弹窗 -->
    <JpmModal v-model:show="createPermitVisible" preset="card" title="新增开工与作业许可" class="w-680px max-w-95vw">
      <JpmForm label-placement="left" :label-width="100">
        <div class="form-grid-2">
          <JpmFormItem label="许可类型">
            <JpmSelect v-model:value="permitForm.permitType" :options="PERMIT_TYPE_OPTIONS" />
          </JpmFormItem>
          <JpmFormItem label="风险等级">
            <JpmSelect v-model:value="permitForm.hazardLevel" :options="HAZARD_LEVEL_OPTIONS" />
          </JpmFormItem>
          <JpmFormItem label="所属项目">
            <JpmSelect v-model:value="permitForm.projectId" :options="projectOptions" @update:value="onPermitProjectChange" />
          </JpmFormItem>
          <JpmFormItem label="关联合同">
            <JpmSelect v-model:value="permitForm.contractId" :options="getContractOptionsByProject(permitForm.projectId)" />
          </JpmFormItem>
          <JpmFormItem label="申请单位">
            <JpmInput v-model:value="permitForm.applyUnit" placeholder="请输入申请施工单位" />
          </JpmFormItem>
          <JpmFormItem label="作业地点">
            <JpmInput v-model:value="permitForm.location" placeholder="请输入具体作业位置" />
          </JpmFormItem>
          <JpmFormItem label="计划开始">
            <JpmDatePicker v-model:formatted-value="permitForm.planStart" type="date" value-format="yyyy-MM-dd" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="计划结束">
            <JpmDatePicker v-model:formatted-value="permitForm.planEnd" type="date" value-format="yyyy-MM-dd" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="现场负责人">
            <JpmInput v-model:value="permitForm.leaderName" placeholder="负责人姓名" />
          </JpmFormItem>
          <JpmFormItem label="联系电话">
            <JpmInput v-model:value="permitForm.leaderPhone" placeholder="负责人电话" />
          </JpmFormItem>
        </div>
        <JpmFormItem label="作业内容">
          <JpmInput v-model:value="permitForm.content" type="textarea" :rows="3" placeholder="请说明作业内容、动火/临水临电安全防护与监护措施" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createPermitVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createPermitSubmitting" @click="handleCreatePermitSubmit">提交并送审</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 发起联合验收弹窗 -->
    <JpmModal v-model:show="createAccVisible" preset="card" title="发起竣工联合验收" class="w-600px max-w-95vw">
      <JpmAlert type="info" :bordered="false" class="mb-12px">
        提交后将自动发起多部门联合验收并行会签，验收通过后可在列表中确认现场隐患销项。
      </JpmAlert>
      <JpmForm label-placement="left" :label-width="96">
        <JpmFormItem label="所属项目">
          <JpmSelect v-model:value="accForm.projectId" :options="projectOptions" @update:value="onAccProjectChange" />
        </JpmFormItem>
        <JpmFormItem label="关联合同">
          <JpmSelect v-model:value="accForm.contractId" :options="getContractOptionsByProject(accForm.projectId)" />
        </JpmFormItem>
        <JpmFormItem label="关联修缮单">
          <JpmSelect v-model:value="accForm.repairId" :options="repairOptions" placeholder="选填，销项时同步关闭" clearable />
        </JpmFormItem>
        <JpmFormItem label="验收日期">
          <JpmDatePicker v-model:formatted-value="accForm.acceptanceDate" type="date" value-format="yyyy-MM-dd" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="验收范围">
          <JpmInput v-model:value="accForm.scopeSummary" type="textarea" :rows="3" placeholder="请填写本次联合验收的工程部位与主要内容" />
        </JpmFormItem>
        <JpmFormItem label="整改项说明">
          <JpmInput v-model:value="accForm.rectifications" type="textarea" :rows="2" placeholder="选填：初步查验发现的待整改项" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createAccVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createAccSubmitting" @click="handleCreateAccSubmit">发起联合验收</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 会签进度抽屉 -->
    <JpmDrawer v-model:show="wfDrawerVisible" :width="780">
      <JpmDrawerContent title="施工过程会签审批进度" closable>
        <JpmSpin :show="wfLoading">
          <WorkflowProgressBar :detail="wfDetail" />
          <div v-if="wfDetail" class="mt-16px flex justify-end">
            <JpmButton type="primary" size="small" @click="wfPrintVisible = true">
              <template #icon><SvgIcon icon="mdi:printer" /></template>
              预览并打印会签单
            </JpmButton>
          </div>
        </JpmSpin>
      </JpmDrawerContent>
    </JpmDrawer>

    <!-- 正式会签单打印弹窗 -->
    <CountersignPrintModal v-model:show="wfPrintVisible" :detail="wfDetail" />
  </JpmCard>
</template>

<style scoped>
.filter-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(220px, 340px));
  gap: 16px;
  margin-bottom: 12px;
}
.filter-item {
  display: flex;
  align-items: center;
  gap: 8px;
}
.filter-label {
  font-size: 13px;
  color: #333;
  white-space: nowrap;
}
.toolbar-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}
.form-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 0 16px;
}
.workers-editor {
  background: #f8fafc;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 10px 12px;
  margin-top: 4px;
}
.worker-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
}
.worker-row:last-child {
  margin-bottom: 0;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f7f8fa;
  color: #333;
  font-weight: 600;
}
</style>

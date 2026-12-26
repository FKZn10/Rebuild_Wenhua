<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import { useAuthStore } from '@/store/modules/auth';
import { useRouter } from 'vue-router';
import type { PaginationProps } from 'naive-ui';
import dayjs from 'dayjs';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import {
  approveSettlementApi,
  createSettlementApi,
  fetchAcceptancesApi,
  fetchSettlementsApi,
  fetchWfInstanceByBizApi,
  pushSettlementAuditApi,
  type CompletionAcceptanceVO,
  type ProjectSettlementVO,
  type WfInstanceDetailVO
} from '@/service/api/campus';
import { fetchContractsApi, type ContractVO } from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan } from '@/utils/common';

defineOptions({ name: 'pay_settlement' });

const router = useRouter();
const authStore = useAuthStore();
const fgStore = useFundGuardStore();

const loading = ref(false);
const list = ref<ProjectSettlementVO[]>([]);
const contracts = ref<ContractVO[]>([]);
const acceptances = ref<CompletionAcceptanceVO[]>([]);

const search = reactive({
  keyword: '',
  status: null as string | null
});

const STATUS_MAP: Record<string, { label: string; color: string }> = {
  SUBMITTED: { label: '已送审', color: '#d97706' },
  PRELIM_DONE: { label: '已初审', color: '#2b85f5' },
  AUDIT_SENT: { label: '已推送审计', color: '#7c3aed' },
  APPROVED: { label: '已审定', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' }
};

const AUDIT_PUSH_MAP: Record<string, { label: string; color: string }> = {
  NONE: { label: '未推送', color: '#9ca3af' },
  NOT_REQUIRED: { label: '无需推送', color: '#9ca3af' },
  PENDING: { label: '待推送审计', color: '#d97706' },
  SENT: { label: '已推送审计', color: '#16a34a' },
  PUSHED: { label: '已推送审计', color: '#16a34a' }
};

const WF_TASK_STATUS_MAP: Record<string, { label: string; color: string }> = {
  PENDING: { label: '待办理', color: '#d97706' },
  COMMUNICATING: { label: '沟通中', color: '#7c3aed' },
  APPROVED: { label: '已同意', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  RETURNED: { label: '已退回', color: '#ea580c' },
  CANCELED: { label: '已取消', color: '#9ca3af' }
};

const ROLE_LABEL: Record<string, string> = {
  ADMIN: '系统管理员',
  OPERATOR: '基建处经办人',
  AUDIT: '审计/投控处',
  FINANCE: '财务处',
  LEADER: '分管校领导'
};

function calcDeductAmount(row: ProjectSettlementVO): number | null {
  if (row.deductAmount != null) return row.deductAmount;
  if (row.approvedAmount != null) return Number((row.submittedAmount - row.approvedAmount).toFixed(2));
  return null;
}

function calcDeductRate(row: ProjectSettlementVO): string {
  if (row.deductRate != null) return `${Number(row.deductRate).toFixed(2)}%`;
  const d = calcDeductAmount(row);
  if (d == null || !row.submittedAmount) return '-';
  return `${((d / row.submittedAmount) * 100).toFixed(2)}%`;
}

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

const rows = computed(() =>
  list.value.filter(item => {
    if (search.status && item.status !== search.status) return false;
    if (search.keyword.trim()) {
      const kw = search.keyword.trim().toLowerCase();
      const matched =
        item.settlementNo.toLowerCase().includes(kw) ||
        (item.projectName || '').toLowerCase().includes(kw) ||
        (item.contractNo || '').toLowerCase().includes(kw) ||
        (item.contractName || '').toLowerCase().includes(kw);
      if (!matched) return false;
    }
    return true;
  })
);

async function loadData() {
  loading.value = true;
  try {
    const [settleRes, conRes, accRes] = await Promise.all([
      fetchSettlementsApi(),
      fetchContractsApi({ page: 1, size: 200 }),
      fetchAcceptancesApi()
    ]);
    list.value = settleRes || [];
    contracts.value = conRes?.rows || [];
    acceptances.value = accRes || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载工程结算台账失败');
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  search.keyword = '';
  search.status = null;
}

function handleExport() {
  exportRowsToCsv(
    '工程结算台账',
    [
      '结算单号',
      '项目名称',
      '合同编号',
      '合同名称',
      '送审造价(元)',
      '初步审核造价(元)',
      '审定造价(元)',
      '核减额(元)',
      '核减率',
      '质保金(元)',
      '质保到期日',
      '审计推送',
      '审批状态'
    ],
    rows.value.map(r => [
      r.settlementNo,
      r.projectName || '-',
      r.contractNo || '-',
      r.contractName || '-',
      r.submittedAmount,
      r.prelimAmount ?? '-',
      r.approvedAmount ?? '-',
      calcDeductAmount(r) ?? '-',
      calcDeductRate(r),
      r.retentionAmount,
      r.retentionDueDate || '-',
      AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE']?.label || r.auditPushStatus || '未推送',
      STATUS_MAP[r.status]?.label || r.status
    ])
  );
}

/* ===== 新增结算送审弹窗 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  contractId: null as number | null,
  acceptanceId: null as number | null,
  submittedAmount: 0,
  retentionRate: 3,
  retentionDueDate: dayjs().add(1, 'year').format('YYYY-MM-DD') as string | null,
  needAuditPush: true
});

const activeContractOptions = computed(() =>
  contracts.value
    .filter(c => ['ACTIVE', 'COMPLETED'].includes(c.status) && c.settledAmount == null &&
      !list.value.some(s => s.contractId === c.id && s.status !== 'REJECTED') &&
      acceptances.value.some(a => a.contractId === c.id && a.status === 'APPROVED' && a.conclusion === 'PASS'))
    .map(c => ({ label: `${c.contractNo} · ${c.contractName}`, value: c.id }))
);

const matchedAcceptanceOptions = computed(() =>
  acceptances.value
    .filter(a => a.contractId === createForm.contractId && a.status === 'APPROVED' && a.conclusion === 'PASS')
    .map(a => ({ label: `${a.acceptanceNo} · ${a.scopeSummary}`, value: a.id }))
);

watch(() => createForm.contractId, id => {
  createForm.acceptanceId = null;
  createForm.submittedAmount = contracts.value.find(c => c.id === id)?.currentAmount ?? 0;
});

function openCreateModal() {
  const first = contracts.value.find(c => c.id === activeContractOptions.value[0]?.value);
  if (!first) {
    $jpm.$message.warning('暂无验收合格且尚未送审的合同');
    return;
  }
  createForm.contractId = first?.id ?? null;
  createForm.acceptanceId = null;
  createForm.submittedAmount = first ? Number(first.currentAmount) : 1000000;
  createForm.retentionRate = 3;
  createForm.retentionDueDate = dayjs().add(1, 'year').format('YYYY-MM-DD');
  createForm.needAuditPush = true;
  createVisible.value = true;
}

async function handleCreateSubmit() {
  if (!createForm.contractId || Number(createForm.submittedAmount || 0) <= 0) {
    $jpm.$message.warning('请选择合同并填写有效的送审造价');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createSettlementApi({
      contractId: createForm.contractId,
      acceptanceId: createForm.acceptanceId || null,
      submittedAmount: Number(createForm.submittedAmount),
      retentionRate: Number(createForm.retentionRate || 0),
      retentionDueDate: createForm.retentionDueDate || undefined,
      needAuditPush: createForm.needAuditPush ? 1 : 0
    });
    $jpm.$message.success(`工程结算单 ${res.settlementNo} 已送审并启动结算审批流`);
    createVisible.value = false;
    await loadData();
  } catch (e: any) {
    $jpm.$message.error(e?.message || '新增结算送审失败');
  } finally {
    createSubmitting.value = false;
  }
}

/* ===== 推送审计弹窗 ===== */
const auditVisible = ref(false);
const auditSubmitting = ref(false);
const auditTarget = ref<ProjectSettlementVO | null>(null);
const auditFeedbackInput = ref('');

function openAuditModal(row: ProjectSettlementVO) {
  auditTarget.value = row;
  auditFeedbackInput.value = row.auditFeedback || '已推送学校审计处/第三方造价咨询机构复核';
  auditVisible.value = true;
}

async function handleAuditPushSubmit() {
  if (!auditTarget.value) return;
  auditSubmitting.value = true;
  try {
    await pushSettlementAuditApi(auditTarget.value.id, {
      auditFeedback: auditFeedbackInput.value.trim() || undefined
    });
    $jpm.$message.success(`结算单 ${auditTarget.value.settlementNo} 已登记模拟审计推送`);
    auditVisible.value = false;
    await loadData();
  } catch (e: any) {
    $jpm.$message.error(e?.message || '推送审计失败');
  } finally {
    auditSubmitting.value = false;
  }
}

/* ===== 审定确认弹窗 ===== */
const approveVisible = ref(false);
const approveSubmitting = ref(false);
const approveTarget = ref<ProjectSettlementVO | null>(null);
const approveForm = reactive({
  prelimAmount: 0,
  approvedAmount: 0,
  retentionRate: 3,
  retentionDueDate: dayjs().add(1, 'year').format('YYYY-MM-DD') as string | null,
  auditFeedback: ''
});

const previewDeduct = computed(() => {
  if (!approveTarget.value) return 0;
  return Number((approveTarget.value.submittedAmount - Number(approveForm.approvedAmount || 0)).toFixed(2));
});

const previewDeductRate = computed(() => {
  if (!approveTarget.value || !approveTarget.value.submittedAmount) return '0.00%';
  return `${((previewDeduct.value / approveTarget.value.submittedAmount) * 100).toFixed(2)}%`;
});

const previewRetention = computed(() =>
  Number(((Number(approveForm.approvedAmount || 0) * Number(approveForm.retentionRate || 0)) / 100).toFixed(2))
);

function openApproveModal(row: ProjectSettlementVO) {
  approveTarget.value = row;
  approveForm.prelimAmount = Number(row.prelimAmount ?? row.submittedAmount);
  approveForm.approvedAmount = Number(row.approvedAmount ?? row.prelimAmount ?? row.submittedAmount);
  approveForm.retentionRate = Number(row.retentionRate ?? 3);
  approveForm.retentionDueDate = row.retentionDueDate || dayjs().add(1, 'year').format('YYYY-MM-DD');
  approveForm.auditFeedback = row.auditFeedback || '经审计复核，核定最终结算造价并按约定预留质保金';
  approveVisible.value = true;
}

async function handleApproveSubmit() {
  if (!approveTarget.value || Number(approveForm.approvedAmount || 0) <= 0) {
    $jpm.$message.warning('请填写有效的审定造价');
    return;
  }
  approveSubmitting.value = true;
  try {
    await approveSettlementApi(approveTarget.value.id, {
      prelimAmount: Number(approveForm.prelimAmount || 0),
      approvedAmount: Number(approveForm.approvedAmount),
      retentionRate: Number(approveForm.retentionRate || 0),
      retentionDueDate: approveForm.retentionDueDate || undefined,
      auditFeedback: approveForm.auditFeedback.trim() || undefined
    });
    $jpm.$message.success(`结算单 ${approveTarget.value.settlementNo} 已审定确认，合同审定结算价与质保金已同步`);
    approveVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '审定确认失败');
  } finally {
    approveSubmitting.value = false;
  }
}

/* ===== 详情与审批进度抽屉 ===== */
const detailVisible = ref(false);
const detailLoading = ref(false);
const detailRow = ref<ProjectSettlementVO | null>(null);
const wfDetail = ref<WfInstanceDetailVO | null>(null);

async function openDetail(row: ProjectSettlementVO) {
  detailRow.value = row;
  detailVisible.value = true;
  detailLoading.value = true;
  wfDetail.value = null;
  try {
    wfDetail.value = await fetchWfInstanceByBizApi('SETTLEMENT_APPROVAL', row.id);
  } catch (e: any) {
    $jpm.$message.warning(e?.message || '会签进度加载失败');
    wfDetail.value = null;
  } finally {
    detailLoading.value = false;
  }
}

function goTodoCenter() {
  detailVisible.value = false;
  void router.push('/todo-center');
}

const columns = useDraggableColumns<ProjectSettlementVO>('pay_settlement', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '结算单号', key: 'settlementNo', width: 125, align: 'center' },
  { title: '项目名称', key: 'projectName', minWidth: 155, ellipsis: { tooltip: true }, render: r => r.projectName || '-' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => r.contractNo || '-' },
  { title: '合同名称', key: 'contractName', minWidth: 180, ellipsis: { tooltip: true }, render: r => r.contractName || '-' },
  { title: '送审造价(元)', key: 'submittedAmount', width: 128, align: 'right', render: r => formatYuan(r.submittedAmount) },
  {
    title: '初步审核造价(元)',
    key: 'prelimAmount',
    width: 135,
    align: 'right',
    render: r => (r.prelimAmount != null ? formatYuan(r.prelimAmount) : '-')
  },
  {
    title: '审定造价(元)',
    key: 'approvedAmount',
    width: 128,
    align: 'right',
    render: r =>
      r.approvedAmount != null
        ? h('span', { class: 'font-600 text-#16a34a' }, formatYuan(r.approvedAmount))
        : '-'
  },
  {
    title: '核减额(元)',
    key: 'deductAmount',
    width: 112,
    align: 'right',
    render: r => {
      const val = calcDeductAmount(r);
      return val != null ? h('span', { style: { color: val > 0 ? '#dc2626' : '#666' } }, formatYuan(val)) : '-';
    }
  },
  {
    title: '核减率',
    key: 'deductRate',
    width: 82,
    align: 'center',
    render: r => calcDeductRate(r)
  },
  { title: '质保金(元)', key: 'retentionAmount', width: 112, align: 'right', render: r => formatYuan(r.retentionAmount) },
  { title: '质保到期日', key: 'retentionDueDate', width: 108, align: 'center', render: r => r.retentionDueDate || '-' },
  {
    title: '审计推送',
    key: 'auditPushStatus',
    width: 95,
    align: 'center',
    render: r => {
      const cfg = AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE'] || { label: r.auditPushStatus || '未推送', color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '12.5px' } }, cfg.label);
    }
  },
  {
    title: '审批状态',
    key: 'status',
    width: 92,
    align: 'center',
    render: r => {
      const cfg = STATUS_MAP[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color, fontWeight: 500 } }, cfg.label);
    }
  },
  {
    title: '操作',
    key: 'actions',
    width: 195,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openDetail(row) }, '详情')
      ];
      if (row.status !== 'APPROVED' && row.status !== 'REJECTED') {
        if (['ADMIN', 'AUDIT', 'OPERATOR'].includes(authStore.activeRoleCode)) {
          links.push(h('a', { class: 'text-#7c3aed cursor-pointer hover:underline', onClick: () => openAuditModal(row) }, '推送审计'));
        }
        if (row.wfInstanceId) {
          links.push(h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: goTodoCenter }, '待办中心'));
        } else if (['ADMIN', 'AUDIT', 'LEADER'].includes(authStore.activeRoleCode)) {
          links.push(h('a', { class: 'text-#16a34a cursor-pointer hover:underline', onClick: () => openApproveModal(row) }, '审定确认'));
        }
      }
      return h('div', { class: 'flex items-center justify-center gap-10px text-13px' }, links);
    }
  }
]);

onMounted(() => {
  void loadData();
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <div class="filter-row">
      <div class="filter-item">
        <span class="filter-label">关键词：</span>
        <JpmInput v-model:value="search.keyword" placeholder="结算单号 / 项目 / 合同编号或名称" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">审批状态：</span>
        <JpmSelect
          v-model:value="search.status"
          :options="[
            { label: '已送审', value: 'SUBMITTED' },
            { label: '已初审', value: 'PRELIM_DONE' },
            { label: '已推送审计', value: 'AUDIT_SENT' },
            { label: '已审定', value: 'APPROVED' },
            { label: '已驳回', value: 'REJECTED' }
          ]"
          placeholder="请选择"
          clearable
          class="flex-1"
        />
      </div>
    </div>

    <div class="toolbar-row">
      <JpmButton type="primary" size="small" :loading="loading" @click="loadData">
        <template #icon><SvgIcon icon="mdi:magnify" /></template>
        查询
      </JpmButton>
      <JpmButton size="small" @click="handleReset">重置</JpmButton>
      <JpmButton type="primary" size="small" @click="openCreateModal">
        <template #icon><SvgIcon icon="mdi:plus" /></template>
        新增结算送审
      </JpmButton>
      <JpmButton size="small" @click="handleExport">
        <template #icon><SvgIcon icon="mdi:download" /></template>
        导出
      </JpmButton>
    </div>

    <NDataTable
      :columns="columns"
      :data="rows"
      :loading="loading"
      :pagination="pagination"
      :bordered="true"
      :single-line="false"
      size="medium"
      :scroll-x="2080"
    />

    <!-- 新增结算送审弹窗 -->
    <JpmModal v-model:show="createVisible" preset="card" title="新增工程结算送审" class="w-580px">
      <JpmForm label-placement="left" :label-width="110">
        <JpmFormItem label="关联合同">
          <JpmSelect v-model:value="createForm.contractId" :options="activeContractOptions" filterable placeholder="请选择执行中合同" />
        </JpmFormItem>
        <JpmFormItem label="关联竣工验收">
          <JpmSelect
            v-model:value="createForm.acceptanceId"
            :options="matchedAcceptanceOptions"
            filterable
            clearable
            placeholder="选填：关联已完成的竣工验收单"
          />
        </JpmFormItem>
        <JpmFormItem label="送审造价(元)">
          <JpmInputNumber v-model:value="createForm.submittedAmount" :min="1" :step="50000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="质保金比例(%)">
          <JpmInputNumber v-model:value="createForm.retentionRate" :min="0" :max="20" :step="0.5" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="质保金到期日">
          <JpmDatePicker
            v-model:formatted-value="createForm.retentionDueDate"
            type="date"
            value-format="yyyy-MM-dd"
            class="w-full"
          />
        </JpmFormItem>
        <JpmFormItem label="需推送审计处">
          <JpmSwitch v-model:value="createForm.needAuditPush" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">提交送审</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 推送审计弹窗 -->
    <JpmModal v-model:show="auditVisible" preset="card" title="推送结算至审计处" class="w-520px">
      <div v-if="auditTarget" class="flex flex-col gap-12px">
        <div class="rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
          <div class="font-600 text-#1f2937">{{ auditTarget.settlementNo }} · {{ auditTarget.contractName || auditTarget.contractNo }}</div>
          <div class="mt-4px">送审造价：¥{{ formatYuan(auditTarget.submittedAmount) }}</div>
        </div>
        <JpmForm label-placement="left" :label-width="92">
          <JpmFormItem label="审计回执/意见">
            <JpmInput
              v-model:value="auditFeedbackInput"
              type="textarea"
              :rows="3"
              placeholder="可填写推送说明或审计处回执意见"
            />
          </JpmFormItem>
        </JpmForm>
      </div>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="auditVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="auditSubmitting" @click="handleAuditPushSubmit">确认推送</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 审定确认弹窗 -->
    <JpmModal v-model:show="approveVisible" preset="card" title="工程结算审定确认" class="w-560px">
      <div v-if="approveTarget" class="flex flex-col gap-12px">
        <div class="rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
          <div class="font-600 text-#1f2937">{{ approveTarget.settlementNo }} · {{ approveTarget.contractName || approveTarget.contractNo }}</div>
          <div class="mt-4px">送审造价：<strong>¥{{ formatYuan(approveTarget.submittedAmount) }}</strong></div>
        </div>
        <JpmForm label-placement="left" :label-width="112">
          <JpmFormItem label="初步审核造价(元)">
            <JpmInputNumber v-model:value="approveForm.prelimAmount" :min="0" :step="10000" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="审定造价(元)">
            <JpmInputNumber v-model:value="approveForm.approvedAmount" :min="1" :step="10000" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="质保金比例(%)">
            <JpmInputNumber v-model:value="approveForm.retentionRate" :min="0" :max="20" :step="0.5" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="质保金到期日">
            <JpmDatePicker
              v-model:formatted-value="approveForm.retentionDueDate"
              type="date"
              value-format="yyyy-MM-dd"
              class="w-full"
            />
          </JpmFormItem>
          <JpmFormItem label="审定结论意见">
            <JpmInput v-model:value="approveForm.auditFeedback" type="textarea" :rows="2" />
          </JpmFormItem>
        </JpmForm>
        <JpmAlert type="info" :bordered="false">
          实时试算：核减额 <strong>¥{{ formatYuan(previewDeduct) }}</strong>（核减率 <strong>{{ previewDeductRate }}</strong>）｜ 预留质保金 <strong>¥{{ formatYuan(previewRetention) }}</strong>
        </JpmAlert>
      </div>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="approveVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="approveSubmitting" @click="handleApproveSubmit">确认审定</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 详情抽屉 -->
    <JpmDrawer v-model:show="detailVisible" :width="600">
      <JpmDrawerContent :title="`工程结算详情 - ${detailRow?.settlementNo || ''}`" closable>
        <JpmSpin :show="detailLoading">
          <div v-if="detailRow" class="flex flex-col gap-14px">
            <JpmDescriptions :column="2" bordered size="small">
              <JpmDescriptionsItem label="结算单号">{{ detailRow.settlementNo }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审批状态">{{ STATUS_MAP[detailRow.status]?.label || detailRow.status }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="项目名称" :span="2">{{ detailRow.projectName || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="关联合同" :span="2">{{ detailRow.contractNo }} · {{ detailRow.contractName }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="送审造价">¥{{ formatYuan(detailRow.submittedAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="初步审核造价">{{ detailRow.prelimAmount != null ? `¥${formatYuan(detailRow.prelimAmount)}` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审定造价">{{ detailRow.approvedAmount != null ? `¥${formatYuan(detailRow.approvedAmount)}` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="核减额 / 核减率">{{ calcDeductAmount(detailRow) != null ? `¥${formatYuan(calcDeductAmount(detailRow))} (${calcDeductRate(detailRow)})` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="质保金">¥{{ formatYuan(detailRow.retentionAmount) }}（{{ detailRow.retentionRate }}%）</JpmDescriptionsItem>
              <JpmDescriptionsItem label="质保到期日">{{ detailRow.retentionDueDate || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审计推送">{{ AUDIT_PUSH_MAP[detailRow.auditPushStatus || 'NONE']?.label || detailRow.auditPushStatus || '未推送' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审定时间">{{ detailRow.approvedAt || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审计/审定意见" :span="2">{{ detailRow.auditFeedback || '-' }}</JpmDescriptionsItem>
            </JpmDescriptions>

            <JpmDivider>结算审批会签进度</JpmDivider>
            <div v-if="wfDetail" class="flex flex-col gap-10px">
              <div class="flex items-center justify-between rounded-4px bg-#f8f9fb px-12px py-8px text-12.5px">
                <div>
                  <span class="font-600 text-#1f2937">{{ wfDetail.instance.instanceNo }}</span>
                  <span class="ml-10px text-#4b5563">当前节点：{{ wfDetail.instance.currentNodeName || '已办结' }}</span>
                </div>
                <JpmButton size="tiny" type="primary" @click="goTodoCenter">前往待办中心办理</JpmButton>
              </div>
              <div v-for="task in wfDetail.tasks" :key="task.id" class="border border-#ebeef5 rounded-4px p-10px text-12.5px">
                <div class="flex justify-between font-600 mb-4px">
                  <span>第 {{ task.stepOrder }} 步 · {{ task.nodeName }}（{{ ROLE_LABEL[task.assigneeRole] || task.assigneeRole }}）</span>
                  <span :style="{ color: WF_TASK_STATUS_MAP[task.status]?.color || '#666' }">
                    {{ WF_TASK_STATUS_MAP[task.status]?.label || task.status }}
                  </span>
                </div>
                <div class="text-#606266">办理人：{{ task.assigneeName || '待签收' }} ｜ 意见：{{ task.actionComment || '-' }}</div>
                <div class="mt-2px text-#909399">{{ task.handledAt || task.createdAt }}</div>
              </div>
            </div>
            <JpmEmpty v-else description="暂无关联审批会签记录" />
          </div>
        </JpmSpin>
      </JpmDrawerContent>
    </JpmDrawer>
  </JpmCard>
</template>

<style scoped>
.filter-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(220px, 320px));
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
:deep(.n-data-table .n-data-table-th) {
  background-color: #f7f8fa;
  color: #333;
  font-weight: 600;
}
</style>

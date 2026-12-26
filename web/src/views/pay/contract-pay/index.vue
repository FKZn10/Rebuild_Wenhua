<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import dayjs from 'dayjs';
import { useRouter } from 'vue-router';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { useAuthStore } from '@/store/modules/auth';
import {
  approvePaymentApi,
  assessPaymentApi,
  cancelApprovedPaymentApi,
  createPaymentApi,
  fetchContractsApi,
  fetchPaymentDetailApi,
  fetchPaymentsApi,
  rejectPaymentApi,
  settlePaymentApi,
  withdrawPaymentApi,
  type ApprovalRecordVO,
  type ContractVO,
  type PaymentApplyVO
} from '@/service/api/fundGuard';
import { fetchWfInstanceByBizApi, type WfInstanceDetailVO } from '@/service/api/campus';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'pay_contract-pay' });

const router = useRouter();
const fgStore = useFundGuardStore();
const projectStore = useProjectStore();
const authStore = useAuthStore();

const loading = ref(false);
const payments = ref<PaymentApplyVO[]>([]);
const contracts = ref<ContractVO[]>([]);

const search = reactive({
  projectName: '',
  contractName: '',
  status: null as string | null
});

const FUND_SOURCE_MAP: Record<string, string> = {
  FISCAL: '财政拨款',
  SELF_FUNDED: '学校自筹'
};

const AUDIT_PUSH_MAP: Record<string, { label: string; color: string }> = {
  NONE: { label: '无需推送', color: '#9ca3af' },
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

async function loadData() {
  loading.value = true;
  try {
    const [payRes, conRes] = await Promise.all([
      fetchPaymentsApi({ page: 1, size: 200 }),
      fetchContractsApi({ page: 1, size: 200 })
    ]);
    payments.value = payRes?.rows || [];
    contracts.value = conRes?.rows || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载付款台账失败');
  } finally {
    loading.value = false;
  }
}

function getContract(contractId: number) {
  return contracts.value.find(c => c.id === contractId);
}

function getContractCap(c: ContractVO) {
  return c.maxPayAmount ?? Number(((c.currentAmount * c.maxPayRatio) / 100).toFixed(2));
}

function handleReset() {
  search.projectName = '';
  search.contractName = '';
  search.status = null;
}

const rows = computed(() =>
  payments.value.filter(p => {
    if (projectStore.currentProjectId && p.projectId !== projectStore.currentProjectId) return false;
    const pName = p.projectName || '';
    const cName = p.contractName || getContract(p.contractId)?.contractName || '';
    const cNo = p.contractNo || getContract(p.contractId)?.contractNo || '';
    if (search.projectName && !pName.includes(search.projectName.trim())) return false;
    if (
      search.contractName &&
      !cName.includes(search.contractName.trim()) &&
      !cNo.toLowerCase().includes(search.contractName.trim().toLowerCase())
    ) {
      return false;
    }
    if (search.status && p.status !== search.status) return false;
    return true;
  })
);

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

function handleExport() {
  exportRowsToCsv(
    '合同支付台账',
    [
      '付款单号',
      '项目名称',
      '合同编号',
      '付款事由',
      '收款单位',
      '款项类型',
      '资金来源',
      '申请金额(元)',
      '核定金额(元)',
      '核减(元)',
      '结算款',
      '审计推送',
      '发票号',
      '凭证号',
      '申请人',
      '状态'
    ],
    rows.value.map(r => [
      r.applyNo,
      r.projectName || '-',
      r.contractNo || '-',
      r.remark || '-',
      r.counterpartyName || '-',
      STAGE_LABEL[r.payStage] || r.payStage,
      FUND_SOURCE_MAP[r.fundSource || ''] || r.fundSource || '-',
      r.applyAmount,
      r.approvedAmount ?? '-',
      r.deductAmount ?? 0,
      r.isSettlement || r.payStage === 'SETTLEMENT' ? '是' : '否',
      AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE']?.label || r.auditPushStatus || '无需推送',
      r.invoiceNo || '-',
      r.voucherNo || '-',
      r.applicant,
      STATUS_LABEL[r.status] || r.status
    ])
  );
}

/* ===== 详情与会签/审批轨迹抽屉 ===== */
const timelineVisible = ref(false);
const timelineLoading = ref(false);
const activePayment = ref<PaymentApplyVO | null>(null);
const activeApprovals = ref<ApprovalRecordVO[]>([]);
const wfDetail = ref<WfInstanceDetailVO | null>(null);

async function openTimeline(row: PaymentApplyVO) {
  activePayment.value = row;
  timelineVisible.value = true;
  timelineLoading.value = true;
  activeApprovals.value = [];
  wfDetail.value = null;
  try {
    const [detailRes, wfRes] = await Promise.allSettled([
      fetchPaymentDetailApi(row.id),
      fetchWfInstanceByBizApi('PAYMENT_APPLY', row.id)
    ]);
    if (detailRes.status === 'fulfilled' && detailRes.value) {
      activeApprovals.value = detailRes.value.approvals || [];
    }
    if (wfRes.status === 'fulfilled') {
      wfDetail.value = wfRes.value;
    } else {
      $jpm.$message.warning(wfRes.reason?.message || '会签进度加载失败');
    }
    if (detailRes.status === 'rejected') $jpm.$message.error(detailRes.reason?.message || '单据详情加载失败');
  } finally {
    timelineLoading.value = false;
  }
}

function goTodoCenter() {
  timelineVisible.value = false;
  void router.push('/todo-center');
}

/* ===== 新增付款申请弹窗 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  contractId: null as number | null,
  payStage: 'PROGRESS' as PaymentApplyVO['payStage'],
  applyAmount: 500000,
  fundSource: 'FISCAL',
  needAuditPush: false,
  startWorkflow: true,
  invoiceNo: '',
  idempotencyKey: '',
  remark: '工程计量进度款申请'
});

function openCreateModal() {
  createForm.contractId = activeContractOptions.value[0]?.value ?? null;
  createForm.payStage = selectedContract.value?.settledAmount != null ? 'SETTLEMENT' : 'PROGRESS';
  createForm.applyAmount = 500000;
  createForm.fundSource = 'FISCAL';
  createForm.needAuditPush = false;
  createForm.startWorkflow = true;
  createForm.invoiceNo = '';
  createForm.idempotencyKey = `pay-req-${Date.now()}`;
  createForm.remark = '工程计量进度款申请';
  createVisible.value = true;
}

const activeContractOptions = computed(() =>
  contracts.value
    .filter(c => c.status === 'ACTIVE' || (c.status === 'COMPLETED' && c.settledAmount != null))
    .map(c => ({ label: `${c.contractNo} · ${c.contractName}`, value: c.id }))
);

const selectedContract = computed(() => contracts.value.find(c => c.id === createForm.contractId) || null);
watch(selectedContract, contract => {
  if (contract) createForm.payStage = contract.settledAmount != null ? 'SETTLEMENT' : 'PROGRESS';
});
const maxAllowedThisApply = computed(() => {
  const c = selectedContract.value;
  if (!c) return 0;
  const used = c.paidAmount + c.frozenAmount;
  const retention = c.remainingRetention ?? c.retentionAmount ?? 0;
  if (createForm.payStage === 'RETENTION') {
    if (!c.retentionDueDate || dayjs().isBefore(c.retentionDueDate, 'day')) return 0;
    return Math.max(0, Math.min(retention, Number(((c.settledAmount ?? 0) - used).toFixed(2))));
  }
  if (createForm.payStage === 'SETTLEMENT') {
    return Math.max(0, Number(((c.settledAmount ?? 0) - retention - used).toFixed(2)));
  }
  return c.settledAmount != null ? 0 : Math.max(0, Number((getContractCap(c) - used).toFixed(2)));
});

async function handleCreateSubmit() {
  if (!createForm.contractId) {
    $jpm.$message.warning('请选择执行中的合同');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createPaymentApi({
      contractId: createForm.contractId,
      payStage: createForm.payStage,
      applyAmount: Number(createForm.applyAmount || 0),
      fundSource: createForm.fundSource,
      isSettlement: createForm.payStage === 'SETTLEMENT' ? 1 : 0,
      needAuditPush: createForm.needAuditPush ? 1 : 0,
      startWorkflow: createForm.startWorkflow,
      invoiceNo: createForm.invoiceNo.trim() || undefined,
      idempotencyKey: createForm.idempotencyKey.trim() || `pay-req-${Date.now()}`,
      remark: createForm.remark.trim() || '工程款申请',
      applicant: authStore.userInfo.userName
    });
    $jpm.$message.success(`付款申请 ${res.applyNo} 已提交，冻结额度 ¥${formatYuan(res.applyAmount)}`);
    createVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '提交付款申请失败');
  } finally {
    createSubmitting.value = false;
  }
}

/* ===== 投控部分核减弹窗 ===== */
const assessVisible = ref(false);
const assessSubmitting = ref(false);
const assessTarget = ref<PaymentApplyVO | null>(null);
const assessForm = reactive({
  approvedAmount: 0,
  deductReason: '根据现场复核工程量与定额标准予以核减'
});

const assessReleaseDelta = computed(() => {
  if (!assessTarget.value) return 0;
  return Math.max(0, Number((assessTarget.value.applyAmount - Number(assessForm.approvedAmount || 0)).toFixed(2)));
});

function openAssessModal(row: PaymentApplyVO) {
  assessTarget.value = row;
  assessForm.approvedAmount = Number(row.approvedAmount ?? row.applyAmount);
  assessForm.deductReason = row.deductReason || '根据审计/投控复核工程量予以核减';
  assessVisible.value = true;
}

async function handleAssessSubmit() {
  if (!assessTarget.value) return;
  const approved = Number(assessForm.approvedAmount || 0);
  if (approved <= 0 || approved > assessTarget.value.applyAmount) {
    $jpm.$message.warning('核定金额需大于 0 且不超过原申请金额');
    return;
  }
  assessSubmitting.value = true;
  try {
    await assessPaymentApi(assessTarget.value.id, {
      approvedAmount: approved,
      deductReason: assessForm.deductReason.trim() || undefined,
      operator: authStore.userInfo.userName
    });
    $jpm.$message.success(
      `投控核定完成，核定金额 ¥${formatYuan(approved)}，已释放冻结差额 ¥${formatYuan(assessReleaseDelta.value)}`
    );
    assessVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '投控核减操作失败');
  } finally {
    assessSubmitting.value = false;
  }
}

async function handleApprove(row: PaymentApplyVO) {
  try {
    const res = await approvePaymentApi(row.id, { approver: authStore.userInfo.userName, comment: '计量资料齐全，同意支付' });
    $jpm.$message.success(`${res.applyNo} 审批通过，待财务确认拨付`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '审批失败');
  }
}

async function handleReject(row: PaymentApplyVO) {
  try {
    const res = await rejectPaymentApi(row.id, { approver: authStore.userInfo.userName, comment: '审批退回' });
    $jpm.$message.warning(`${res.applyNo} 已驳回，冻结额度已释放`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '驳回失败');
  }
}

async function handleWithdraw(row: PaymentApplyVO) {
  try {
    const res = await withdrawPaymentApi(row.id, { operator: authStore.userInfo.userName, comment: '经办人主动撤回' });
    $jpm.$message.warning(`${res.applyNo} 已撤回，冻结额度已释放`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '撤回失败');
  }
}

async function handleSettle(row: PaymentApplyVO) {
  try {
    const res = await settlePaymentApi(row.id, { operator: authStore.userInfo.userName });
    $jpm.$message.success(`${res.applyNo} 已完成拨付（凭证 ${res.voucherNo || '-'}），冻结额已转实付`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '财务拨付失败');
  }
}

async function handleCancelApproved(row: PaymentApplyVO) {
  try {
    const res = await cancelApprovedPaymentApi(row.id, {
      operator: authStore.userInfo.userName,
      comment: '财务拨付前核查退回，取消待付并释放冻结额度'
    });
    $jpm.$message.warning(`${res.applyNo} 已取消待付，冻结额度已即时释放`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '取消待付失败');
  }
}

const ACTION_LABEL: Record<string, string> = {
  SUBMIT: '提交申请',
  ASSESS: '投控核减',
  APPROVE: '审批通过',
  REJECT: '审批驳回',
  WITHDRAW: '主动撤回',
  VOID: '取消待付',
  PAY: '财务拨付'
};

const STATUS_LABEL: Record<string, string> = {
  DRAFT: '草稿',
  PENDING: '审批中',
  APPROVED: '待拨付',
  PAID: '已支付',
  REJECTED: '已驳回',
  WITHDRAWN: '已撤回'
};

const STAGE_LABEL: Record<string, string> = {
  ADVANCE: '预付款',
  PROGRESS: '进度款',
  SETTLEMENT: '结算款',
  RETENTION: '质保金'
};

const STATUS_TEXT: Record<string, { label: string; color: string }> = {
  PENDING: { label: '审批中', color: '#d97706' },
  APPROVED: { label: '待拨付', color: '#2b85f5' },
  PAID: { label: '已支付', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  WITHDRAWN: { label: '已撤回', color: '#909399' }
};

const columns = useDraggableColumns<PaymentApplyVO>('pay_contract_pay', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '项目名称', key: 'projectName', width: 150, ellipsis: { tooltip: true }, render: r => r.projectName || '-' },
  { title: '付款单号', key: 'applyNo', width: 120, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => r.contractNo || '-' },
  { title: '付款事由', key: 'remark', minWidth: 180, ellipsis: { tooltip: true }, render: r => r.remark || '-' },
  { title: '收款单位', key: 'counterpartyName', minWidth: 155, ellipsis: { tooltip: true }, render: r => r.counterpartyName || '-' },
  { title: '款项类型', key: 'payStage', width: 82, align: 'center', render: r => STAGE_LABEL[r.payStage] || r.payStage },
  {
    title: '资金来源',
    key: 'fundSource',
    width: 90,
    align: 'center',
    render: r => FUND_SOURCE_MAP[r.fundSource || ''] || r.fundSource || '-'
  },
  {
    title: '结算款',
    key: 'isSettlement',
    width: 72,
    align: 'center',
    render: r =>
      h(
        'span',
        { style: { color: r.isSettlement || r.payStage === 'SETTLEMENT' ? '#2b85f5' : '#9ca3af' } },
        r.isSettlement || r.payStage === 'SETTLEMENT' ? '是' : '否'
      )
  },
  { title: '申请金额(元)', key: 'applyAmount', width: 120, align: 'right', render: r => formatYuan(r.applyAmount) },
  {
    title: '核定金额(元)',
    key: 'approvedAmount',
    width: 120,
    align: 'right',
    render: r => (r.approvedAmount != null ? formatYuan(r.approvedAmount) : '-')
  },
  {
    title: '核减(元)',
    key: 'deductAmount',
    width: 105,
    align: 'right',
    render: r =>
      r.deductAmount && r.deductAmount > 0
        ? h('span', { style: { color: '#dc2626', fontWeight: 500 } }, `-${formatYuan(r.deductAmount)}`)
        : '-'
  },
  {
    title: '审计推送',
    key: 'auditPushStatus',
    width: 95,
    align: 'center',
    render: r => {
      const cfg = AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE'] || { label: r.auditPushStatus || '无需推送', color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '12.5px' } }, cfg.label);
    }
  },
  { title: '申请日期', key: 'createdAt', width: 106, align: 'center', render: r => (r.createdAt || '').slice(0, 10) },
  { title: '创建人', key: 'applicant', width: 105, align: 'center', render: r => renderUserAvatarCell(r.applicant) },
  {
    title: '状态',
    key: 'status',
    width: 78,
    align: 'center',
    render(r) {
      const cfg = STATUS_TEXT[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color } }, cfg.label);
    }
  },
  {
    title: '操作',
    key: 'actions',
    width: 235,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openTimeline(row) }, '详情')
      ];
      const role = authStore.activeRoleCode;
      if (row.status === 'PENDING') {
        if (row.wfInstanceId) {
          links.push(h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: goTodoCenter }, '待办中心'));
        } else {
          if (['ADMIN', 'AUDIT'].includes(role)) {
            links.push(h('a', { class: 'text-#d97706 cursor-pointer hover:underline', onClick: () => openAssessModal(row) }, '投控核减'));
          }
          if (role === 'ADMIN') {
            links.push(
              h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => handleApprove(row) }, '通过'),
              h('a', { class: 'text-#dc2626 cursor-pointer hover:underline', onClick: () => handleReject(row) }, '驳回')
            );
          }
        }
        if (['ADMIN', 'OPERATOR'].includes(role)) {
          links.push(h('a', { class: 'text-#606266 cursor-pointer hover:underline', onClick: () => handleWithdraw(row) }, '撤回'));
        }
      } else if (row.status === 'APPROVED' && ['ADMIN', 'FINANCE'].includes(role)) {
        links.push(h('a', { class: 'text-#16a34a cursor-pointer hover:underline', onClick: () => handleSettle(row) }, '确认拨付'));
        links.push(h('a', { class: 'text-#dc2626 cursor-pointer hover:underline', onClick: () => handleCancelApproved(row) }, '取消待付'));
      }
      return h('div', { class: 'flex items-center justify-center gap-8px text-13px' }, links);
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
        <span class="filter-label">项目名称：</span>
        <JpmInput v-model:value="search.projectName" placeholder="请输入" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">合同名称：</span>
        <JpmInput v-model:value="search.contractName" placeholder="合同名称或编号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">流程状态：</span>
        <JpmSelect
          v-model:value="search.status"
          :options="[
            { label: '审批中', value: 'PENDING' },
            { label: '待拨付', value: 'APPROVED' },
            { label: '已支付', value: 'PAID' },
            { label: '已驳回', value: 'REJECTED' },
            { label: '已撤回', value: 'WITHDRAWN' }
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
        新增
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
      :scroll-x="2120"
    />

    <!-- 新增付款申请弹窗 -->
    <JpmModal v-model:show="createVisible" preset="card" title="新增付款申请" class="w-600px">
      <JpmForm label-placement="left" :label-width="108">
        <JpmFormItem label="关联合同">
          <JpmSelect v-model:value="createForm.contractId" :options="activeContractOptions" filterable placeholder="请选择" />
        </JpmFormItem>
        <div v-if="selectedContract" class="mb-12px rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
          合同现价 ¥{{ formatYuan(selectedContract.currentAmount) }} ｜ 进度款上限({{ selectedContract.maxPayRatio }}%) ¥{{ formatYuan(getContractCap(selectedContract)) }} ｜ 本次可申请 ¥{{ formatYuan(maxAllowedThisApply) }}
        </div>
        <JpmFormItem label="款项类型">
          <JpmSelect
            v-model:value="createForm.payStage"
            :options="[
              { label: '预付款', value: 'ADVANCE' },
              { label: '进度款', value: 'PROGRESS' },
              { label: '结算款', value: 'SETTLEMENT' },
              { label: '质保金', value: 'RETENTION' }
            ]"
          />
        </JpmFormItem>

        <JpmAlert v-if="createForm.payStage === 'SETTLEMENT'" type="warning" :bordered="false" class="mb-12px">
          提示：申请「结算款」需先在工程结算台账完成结算审定，且不超过审定结算价口径。
        </JpmAlert>
        <JpmAlert v-if="createForm.payStage === 'RETENTION'" type="info" :bordered="false" class="mb-12px">
          提示：质保金到期且有可退余额方可申请。约定到期日 {{ selectedContract?.retentionDueDate || '未登记' }}。
        </JpmAlert>

        <JpmFormItem label="申请金额(元)">
          <JpmInputNumber v-model:value="createForm.applyAmount" :min="1" :step="50000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="资金来源">
          <JpmSelect
            v-model:value="createForm.fundSource"
            :options="[
              { label: '财政拨款', value: 'FISCAL' },
              { label: '学校自筹', value: 'SELF_FUNDED' }
            ]"
          />
        </JpmFormItem>
        <JpmFormItem label="推送审计处">
          <JpmSwitch v-model:value="createForm.needAuditPush" />
        </JpmFormItem>
        <JpmFormItem label="多部门会签">
          <span class="text-12.5px text-#4b5563">提交后由服务端自动拉起多部门支付会签（不可跳过）</span>
        </JpmFormItem>
        <JpmFormItem label="发票编号">
          <JpmInput v-model:value="createForm.invoiceNo" placeholder="请输入发票号" />
        </JpmFormItem>
        <JpmFormItem label="申报防重号">
          <JpmInput v-model:value="createForm.idempotencyKey" placeholder="自动生成，避免重复提交" />
        </JpmFormItem>
        <JpmFormItem label="付款事由">
          <JpmInput v-model:value="createForm.remark" placeholder="请输入付款说明" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">提交申请</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 投控核减弹窗 -->
    <JpmModal v-model:show="assessVisible" preset="card" title="投控部分核减确认" class="w-520px">
      <div v-if="assessTarget" class="flex flex-col gap-12px">
        <div class="rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
          <div class="font-600 text-#1f2937">{{ assessTarget.applyNo }} · {{ assessTarget.contractName || assessTarget.contractNo }}</div>
          <div class="mt-4px">原申请金额：<strong>¥{{ formatYuan(assessTarget.applyAmount) }}</strong></div>
        </div>
        <JpmForm label-placement="left" :label-width="96">
          <JpmFormItem label="核定金额(元)">
            <JpmInputNumber
              v-model:value="assessForm.approvedAmount"
              :min="1"
              :max="assessTarget.applyAmount"
              :step="10000"
              class="w-full"
            />
          </JpmFormItem>
          <JpmFormItem label="核减理由">
            <JpmInput v-model:value="assessForm.deductReason" type="textarea" :rows="3" placeholder="请说明工程量或计价核减依据" />
          </JpmFormItem>
        </JpmForm>
        <JpmAlert type="warning" :bordered="false">
          本次核减额：<strong>¥{{ formatYuan(assessReleaseDelta) }}</strong>，确认后将立即释放该部分在途冻结额度回合同可用余额。
        </JpmAlert>
      </div>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="assessVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="assessSubmitting" @click="handleAssessSubmit">确认核定</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 详情与会签/审批轨迹抽屉 -->
    <JpmDrawer v-model:show="timelineVisible" :width="600">
      <JpmDrawerContent :title="`付款详情 - ${activePayment?.applyNo || ''}`" closable>
        <JpmSpin :show="timelineLoading">
          <div v-if="activePayment" class="flex flex-col gap-12px">
            <JpmDescriptions :column="2" bordered size="small">
              <JpmDescriptionsItem label="关联合同" :span="2">{{ activePayment.contractNo }} · {{ activePayment.contractName }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="款项类型">{{ STAGE_LABEL[activePayment.payStage] || activePayment.payStage }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="资金来源">{{ FUND_SOURCE_MAP[activePayment.fundSource || ''] || activePayment.fundSource || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="申请金额">¥{{ formatYuan(activePayment.applyAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="核定金额">{{ activePayment.approvedAmount != null ? `¥${formatYuan(activePayment.approvedAmount)}` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="核减金额">{{ activePayment.deductAmount ? `¥${formatYuan(activePayment.deductAmount)}` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审计推送">{{ AUDIT_PUSH_MAP[activePayment.auditPushStatus || 'NONE']?.label || activePayment.auditPushStatus || '无需推送' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="核减理由" :span="2">{{ activePayment.deductReason || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="发票 / 凭证" :span="2">{{ activePayment.invoiceNo || '-' }} / {{ activePayment.voucherNo || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="申报防重号" :span="2">{{ activePayment.idempotencyKey }}</JpmDescriptionsItem>
            </JpmDescriptions>

            <JpmDivider>多部门会签进度</JpmDivider>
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
            <div v-else class="text-12.5px text-#9ca3af px-4px">未关联多部门会签实例</div>

            <JpmDivider>审批操作记录</JpmDivider>
            <div v-for="rec in activeApprovals" :key="rec.id" class="border border-#ebeef5 rounded-4px p-10px text-12.5px">
              <div class="flex justify-between font-600 mb-4px">
                <span>
                  {{ ACTION_LABEL[rec.action] || rec.action }}（{{ STATUS_LABEL[rec.fromStatus] || rec.fromStatus }} →
                  {{ STATUS_LABEL[rec.toStatus] || rec.toStatus }}）
                </span>
                <span class="text-#909399">{{ rec.createdAt }}</span>
              </div>
              <div class="text-#606266">经办人：{{ rec.operator }} ｜ 意见：{{ rec.comment || '-' }}</div>
            </div>
            <JpmEmpty v-if="!activeApprovals.length" description="暂无审批记录" />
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

<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { useAuthStore } from '@/store/modules/auth';
import {
  activateContractApi,
  createContractApi,
  fetchContractDetailApi,
  fetchContractsApi,
  fetchCounterpartiesApi,
  fetchProjectsApi,
  startContractSignApi,
  type ContractVO,
  type CounterpartyVO,
  type FundLedgerVO,
  type ProjectSummaryVO
} from '@/service/api/fundGuard';
import {
  fetchProcurementsApi,
  fetchWfInstanceByBizApi,
  type ProcurementVO,
  type WfInstanceDetailVO
} from '@/service/api/campus';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'contract_list' });

const router = useRouter();
const fgStore = useFundGuardStore();
const projectStore = useProjectStore();
const authStore = useAuthStore();

const loading = ref(false);
const contracts = ref<ContractVO[]>([]);
const projects = ref<ProjectSummaryVO[]>([]);
const counterparties = ref<CounterpartyVO[]>([]);
const procurements = ref<ProcurementVO[]>([]);

const search = reactive({
  projectName: '',
  contractName: '',
  partyName: '',
  status: null as string | null
});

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

function getProjectName(row: ContractVO) {
  return row.projectName || projects.value.find(p => p.id === row.projectId)?.projectName || '-';
}

function getCounterpartyName(row: ContractVO) {
  return row.counterpartyName || counterparties.value.find(c => c.id === row.counterpartyId)?.companyName || '-';
}

function getContractCap(c: ContractVO) {
  return c.maxPayAmount ?? Number(((c.currentAmount * c.maxPayRatio) / 100).toFixed(2));
}

async function loadData() {
  loading.value = true;
  try {
    const [conRes, projRes, cpRes, procRes] = await Promise.all([
      fetchContractsApi({ page: 1, size: 200 }),
      fetchProjectsApi({ page: 1, size: 200 }),
      fetchCounterpartiesApi({ page: 1, size: 200 }),
      fetchProcurementsApi()
    ]);
    contracts.value = conRes?.rows || [];
    projects.value = projRes?.rows || [];
    counterparties.value = cpRes?.rows || [];
    procurements.value = procRes || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载合同台账失败');
  } finally {
    loading.value = false;
  }
}

const rows = computed(() =>
  contracts.value.filter(c => {
    if (projectStore.currentProjectId && c.projectId !== projectStore.currentProjectId) return false;
    const pName = getProjectName(c);
    const cpName = getCounterpartyName(c);
    if (search.projectName && !pName.includes(search.projectName.trim())) return false;
    if (
      search.contractName &&
      !c.contractName.includes(search.contractName.trim()) &&
      !c.contractNo.toLowerCase().includes(search.contractName.trim().toLowerCase())
    ) {
      return false;
    }
    if (search.partyName && !cpName.includes(search.partyName.trim())) return false;
    if (search.status && c.status !== search.status) return false;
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

function handleReset() {
  search.projectName = '';
  search.contractName = '';
  search.partyName = '';
  search.status = null;
}

function handleExport() {
  exportRowsToCsv(
    '合同台账',
    [
      '合同编号',
      '所属类型',
      '项目名称',
      '合同名称',
      '乙方单位',
      '合同签订价(元)',
      '审定结算价(元)',
      '质保金(元)',
      '已付金额(元)',
      '冻结金额(元)',
      '审计推送',
      '签订日期',
      '创建人',
      '状态'
    ],
    rows.value.map(r => [
      r.contractNo,
      r.parentContractId ? '补充协议' : '主合同',
      getProjectName(r),
      r.contractName,
      getCounterpartyName(r),
      r.currentAmount,
      r.settledAmount ?? '-',
      r.retentionAmount ?? 0,
      r.paidAmount,
      r.frozenAmount,
      AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE']?.label || r.auditPushStatus || '无需推送',
      r.signDate || '-',
      r.createdBy,
      r.status === 'ACTIVE' ? '执行中' : '草稿'
    ])
  );
}

/* ===== 新增合同弹窗 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  procurementId: null as number | null,
  parentContractId: null as number | null,
  projectId: null as number | null,
  counterpartyId: null as number | null,
  contractName: '',
  originalAmount: 2000000,
  maxPayRatio: 85,
  needAuditPush: false
});

const procurementOptions = computed(() =>
  procurements.value.filter(p => p.status === 'COMPLETED').map(p => ({
    label: `${p.procNo} · ${p.title}（¥${formatYuan(p.dealAmount)}）`,
    value: p.id
  }))
);

const mainContractOptions = computed(() =>
  contracts.value
    .filter(c => !c.parentContractId && c.status === 'ACTIVE')
    .map(c => ({ label: `${c.contractNo} · ${c.contractName}`, value: c.id }))
);

watch(
  () => createForm.procurementId,
  procId => {
    if (!procId) return;
    const proc = procurements.value.find(p => p.id === procId);
    if (!proc) return;
    createForm.projectId = proc.projectId;
    createForm.counterpartyId = proc.winnerCounterpartyId;
    createForm.originalAmount = Number(proc.dealAmount || 0);
    if (!createForm.contractName.trim()) {
      createForm.contractName = `${proc.title}合同`;
    }
  }
);

watch(
  () => createForm.parentContractId,
  parentId => {
    if (!parentId) return;
    const parent = contracts.value.find(c => c.id === parentId);
    if (!parent) return;
    createForm.projectId = parent.projectId;
    createForm.counterpartyId = parent.counterpartyId;
    if (!createForm.contractName.trim()) {
      createForm.contractName = `${parent.contractName}（补充协议）`;
    }
  }
);

function openCreateModal() {
  createForm.procurementId = null;
  createForm.parentContractId = null;
  createForm.projectId = projectStore.currentProjectId || projects.value[0]?.id || null;
  createForm.counterpartyId = counterparties.value[0]?.id || null;
  createForm.contractName = '';
  createForm.originalAmount = 2000000;
  createForm.maxPayRatio = 85;
  createForm.needAuditPush = false;
  createVisible.value = true;
}

async function handleCreateSubmit() {
  if (!createForm.contractName.trim() || !createForm.projectId || !createForm.counterpartyId) {
    $jpm.$message.warning('请填写完整合同信息');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createContractApi({
      contractName: createForm.contractName.trim(),
      projectId: createForm.projectId,
      counterpartyId: createForm.counterpartyId,
      parentContractId: createForm.parentContractId || null,
      procurementId: createForm.procurementId || null,
      needAuditPush: createForm.needAuditPush ? 1 : 0,
      originalAmount: Number(createForm.originalAmount || 0),
      maxPayRatio: Number(createForm.maxPayRatio || 100),
      createdBy: authStore.userInfo.userName
    });
    $jpm.$message.success(`合同草稿 ${res.contractNo} 创建成功`);
    createVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '创建合同失败');
  } finally {
    createSubmitting.value = false;
  }
}

async function handleStartSign(row: ContractVO) {
  try {
    await startContractSignApi(row.id, { comment: '发起合同多部门并行会签' });
    $jpm.$message.success(`合同 ${row.contractNo} 已发起多部门并行会签，请在待办中心办理`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '发起合同会签失败');
  }
}

async function handleActivate(row: ContractVO) {
  try {
    const res = await activateContractApi(row.id, { operator: authStore.userInfo.userName });
    $jpm.$message.success(`合同 ${res.contractNo} 已直接签约生效`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '合同生效失败');
  }
}

/* ===== 详情抽屉（含补充协议汇总 + 会签进度 + 资金流水） ===== */
const detailVisible = ref(false);
const detailLoading = ref(false);
const activeContract = ref<ContractVO | null>(null);
const contractLedgers = ref<FundLedgerVO[]>([]);
const wfDetail = ref<WfInstanceDetailVO | null>(null);

const childSupplements = computed(() =>
  activeContract.value ? contracts.value.filter(c => c.parentContractId === activeContract.value!.id) : []
);

async function openDetail(row: ContractVO) {
  activeContract.value = row;
  detailVisible.value = true;
  detailLoading.value = true;
  contractLedgers.value = [];
  wfDetail.value = null;
  try {
    const [detailRes, wfRes] = await Promise.allSettled([
      fetchContractDetailApi(row.id),
      fetchWfInstanceByBizApi('CONTRACT_SIGN', row.id)
    ]);
    if (detailRes.status === 'fulfilled' && detailRes.value) {
      contractLedgers.value = detailRes.value.ledgers || [];
    }
    if (wfRes.status === 'fulfilled') {
      wfDetail.value = wfRes.value;
    } else {
      $jpm.$message.warning(wfRes.reason?.message || '会签进度加载失败');
    }
    if (detailRes.status === 'rejected') $jpm.$message.error(detailRes.reason?.message || '单据详情加载失败');
  } finally {
    detailLoading.value = false;
  }
}

function goTodoCenter() {
  detailVisible.value = false;
  void router.push('/todo-center');
}

const columns = useDraggableColumns<ContractVO>('contract_list', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  {
    title: '所属类型',
    key: 'parentContractId',
    width: 88,
    align: 'center',
    render: r =>
      h(
        'span',
        {
          style: {
            color: r.parentContractId ? '#7c3aed' : '#2b85f5',
            fontWeight: 500,
            fontSize: '12.5px'
          }
        },
        r.parentContractId ? '补充协议' : '主合同'
      )
  },
  { title: '项目名称', key: 'projectId', minWidth: 150, ellipsis: { tooltip: true }, render: r => getProjectName(r) },
  { title: '合同名称', key: 'contractName', minWidth: 200, ellipsis: { tooltip: true } },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center' },
  { title: '乙方单位', key: 'counterpartyId', minWidth: 165, ellipsis: { tooltip: true }, render: r => getCounterpartyName(r) },
  { title: '合同签订价(元)', key: 'currentAmount', width: 130, align: 'right', render: r => formatYuan(r.currentAmount) },
  {
    title: '审定结算价(元)',
    key: 'settledAmount',
    width: 130,
    align: 'right',
    render: r => (r.settledAmount != null ? formatYuan(r.settledAmount) : '-')
  },
  {
    title: '质保金(元)',
    key: 'retentionAmount',
    width: 112,
    align: 'right',
    render: r => (r.retentionAmount ? formatYuan(r.retentionAmount) : '-')
  },
  { title: '已付金额(元)', key: 'paidAmount', width: 120, align: 'right', render: r => formatYuan(r.paidAmount) },
  { title: '冻结金额(元)', key: 'frozenAmount', width: 115, align: 'right', render: r => formatYuan(r.frozenAmount) },
  {
    title: '审计推送',
    key: 'auditPushStatus',
    width: 96,
    align: 'center',
    render: r => {
      const cfg = AUDIT_PUSH_MAP[r.auditPushStatus || 'NONE'] || { label: r.auditPushStatus || '无需推送', color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '12.5px' } }, cfg.label);
    }
  },
  { title: '签订日期', key: 'signDate', width: 108, align: 'center', render: r => r.signDate || '-' },
  { title: '创建人', key: 'createdBy', width: 105, align: 'center', render: r => renderUserAvatarCell(r.createdBy) },
  {
    title: '状态',
    key: 'status',
    width: 78,
    align: 'center',
    render: r =>
      h(
        'span',
        { style: { color: r.status === 'ACTIVE' ? '#16a34a' : '#d97706', fontSize: '13px' } },
        r.status === 'ACTIVE' ? '执行中' : '草稿'
      )
  },
  {
    title: '操作',
    key: 'actions',
    width: 180,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openDetail(row) }, '详情')
      ];
      if (row.status === 'DRAFT' && ['ADMIN', 'OPERATOR'].includes(authStore.activeRoleCode)) {
        if (!row.wfInstanceId) {
          links.push(
            h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => handleStartSign(row) }, '发起会签')
          );
        } else if (row.workflowStatus === 'RUNNING') {
          links.push(h('span', { class: 'text-#d97706 text-12px' }, '会签中'));
        } else {
          links.push(h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => handleStartSign(row) }, '重新发起会签'));
        }
      } else if (row.status === 'ACTIVE') {
        links.push(h('span', { class: 'text-#c0c4cc' }, '已生效'));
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
        <span class="filter-label">项目名称：</span>
        <JpmInput v-model:value="search.projectName" placeholder="请输入" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">合同名称：</span>
        <JpmInput v-model:value="search.contractName" placeholder="合同名称或编号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">乙方单位：</span>
        <JpmInput v-model:value="search.partyName" placeholder="请输入" clearable />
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
      :scroll-x="1920"
    />

    <JpmModal v-model:show="createVisible" preset="card" title="新增合同" class="w-580px">
      <JpmForm label-placement="left" :label-width="108">
        <JpmFormItem label="关联采购结果">
          <JpmSelect
            v-model:value="createForm.procurementId"
            :options="procurementOptions"
            filterable
            clearable
            placeholder="选填：选择采购结果将自动带出项目、乙方与成交价"
          />
        </JpmFormItem>
        <JpmFormItem label="归属主合同">
          <JpmSelect
            v-model:value="createForm.parentContractId"
            :options="mainContractOptions"
            filterable
            clearable
            placeholder="选填：仅新增补充协议时选择归属主合同"
          />
        </JpmFormItem>
        <JpmFormItem label="项目名称">
          <JpmSelect
            v-model:value="createForm.projectId"
            :options="projects.map(p => ({ label: `${p.projectCode} · ${p.projectName}`, value: p.id }))"
            filterable
          />
        </JpmFormItem>
        <JpmFormItem label="乙方单位">
          <JpmSelect
            v-model:value="createForm.counterpartyId"
            :options="counterparties.map(c => ({ label: c.companyName, value: c.id }))"
            filterable
          />
        </JpmFormItem>
        <JpmFormItem label="合同名称">
          <JpmInput v-model:value="createForm.contractName" placeholder="请输入合同名称" />
        </JpmFormItem>
        <JpmFormItem label="合同签订价(元)">
          <JpmInputNumber v-model:value="createForm.originalAmount" :min="1" :step="100000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="支付上限(%)">
          <JpmInputNumber v-model:value="createForm.maxPayRatio" :min="1" :max="100" :step="5" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="推送审计处">
          <div class="flex items-center gap-10px">
            <JpmSwitch v-model:value="createForm.needAuditPush" />
            <span class="text-12px text-#6b7280">开启后合同会签流转将标记需推送审计处备案</span>
          </div>
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">保存草稿</JpmButton>
        </div>
      </template>
    </JpmModal>

    <JpmDrawer v-model:show="detailVisible" :width="680">
      <JpmDrawerContent :title="`合同详情 - ${activeContract?.contractNo || ''}`" closable>
        <JpmSpin :show="detailLoading">
          <div v-if="activeContract" class="flex flex-col gap-14px">
            <JpmDescriptions :column="2" bordered size="small">
              <JpmDescriptionsItem label="所属类型">{{ activeContract.parentContractId ? '补充协议' : '主合同' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审计推送">{{ AUDIT_PUSH_MAP[activeContract.auditPushStatus || 'NONE']?.label || activeContract.auditPushStatus || '无需推送' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="项目名称">{{ getProjectName(activeContract) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="乙方单位">{{ getCounterpartyName(activeContract) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="签约原价">¥{{ formatYuan(activeContract.originalAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="累计变更">¥{{ formatYuan(activeContract.changeAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="合同现价">¥{{ formatYuan(activeContract.currentAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="支付上限">{{ activeContract.maxPayRatio }}%（¥{{ formatYuan(getContractCap(activeContract)) }}）</JpmDescriptionsItem>
              <JpmDescriptionsItem label="审定结算价">{{ activeContract.settledAmount != null ? `¥${formatYuan(activeContract.settledAmount)}` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="预留质保金">{{ activeContract.retentionAmount ? `¥${formatYuan(activeContract.retentionAmount)}（到期：${activeContract.retentionDueDate || '-'}）` : '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="累计实付">¥{{ formatYuan(activeContract.paidAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="在途冻结">¥{{ formatYuan(activeContract.frozenAmount) }}</JpmDescriptionsItem>
            </JpmDescriptions>

            <!-- 补充协议汇总 -->
            <template v-if="childSupplements.length">
              <JpmDivider>关联补充协议汇总（{{ childSupplements.length }} 份）</JpmDivider>
              <div v-for="sub in childSupplements" :key="sub.id" class="border border-#ebeef5 rounded-4px p-10px text-12.5px flex justify-between items-center">
                <div>
                  <span class="font-600 text-#1f2937">{{ sub.contractNo }} · {{ sub.contractName }}</span>
                  <div class="text-#6b7280 mt-2px">签订价：¥{{ formatYuan(sub.currentAmount) }} ｜ 已付：¥{{ formatYuan(sub.paidAmount) }}</div>
                </div>
                <span :style="{ color: sub.status === 'ACTIVE' ? '#16a34a' : '#d97706' }">{{ sub.status === 'ACTIVE' ? '执行中' : '草稿' }}</span>
              </div>
            </template>

            <!-- 会签进度 -->
            <JpmDivider>合同会签进度</JpmDivider>
            <div v-if="wfDetail" class="flex flex-col gap-10px">
              <div class="flex items-center justify-between rounded-4px bg-#f8f9fb px-12px py-8px text-12.5px">
                <div>
                  <span class="font-600 text-#1f2937">流程单号：{{ wfDetail.instance.instanceNo }}</span>
                  <span class="ml-12px text-#4b5563">当前节点：{{ wfDetail.instance.currentNodeName || '已办结' }}</span>
                  <span class="ml-12px text-#2b85f5">状态：{{ wfDetail.instance.status }}</span>
                </div>
                <JpmButton size="tiny" type="primary" @click="goTodoCenter">前往待办中心办理</JpmButton>
              </div>
              <div v-for="task in wfDetail.tasks" :key="task.id" class="border border-#ebeef5 rounded-4px p-10px text-12.5px">
                <div class="flex justify-between items-center font-600 mb-4px">
                  <span>第 {{ task.stepOrder }} 步 · {{ task.nodeName }}（{{ ROLE_LABEL[task.assigneeRole] || task.assigneeRole }}）</span>
                  <span :style="{ color: WF_TASK_STATUS_MAP[task.status]?.color || '#666' }">
                    {{ WF_TASK_STATUS_MAP[task.status]?.label || task.status }}
                  </span>
                </div>
                <div class="text-#606266">
                  办理人：{{ task.assigneeName || '待签收' }} ｜ 意见：{{ task.actionComment || '-' }}
                </div>
                <div class="mt-2px text-#909399">{{ task.handledAt || task.createdAt }}</div>
              </div>
            </div>
            <div v-else class="flex items-center justify-between rounded-4px bg-#f8f9fb px-12px py-10px text-12.5px text-#6b7280">
              <span>尚未发起多部门合同会签流程</span>
              <JpmButton size="tiny" @click="goTodoCenter">前往待办中心</JpmButton>
            </div>

            <JpmDivider>资金变动流水（{{ contractLedgers.length }} 笔）</JpmDivider>
            <div v-for="item in contractLedgers" :key="item.id" class="border border-#ebeef5 rounded-4px p-10px text-12.5px">
              <div class="flex justify-between font-600 mb-4px">
                <span>{{ item.ledgerNo }} · {{ item.bizNo }}</span>
                <span class="text-#909399">{{ item.createdAt }}</span>
              </div>
              <div class="text-#606266">
                发生额 ¥{{ formatYuan(item.deltaAmount) }} ｜ 冻结 {{ formatYuan(item.beforeFrozen) }} → {{ formatYuan(item.afterFrozen) }} ｜ 实付 {{ formatYuan(item.beforePaid) }} → {{ formatYuan(item.afterPaid) }}
              </div>
              <div class="mt-4px text-#909399">{{ item.operator }} · {{ item.remark }}</div>
            </div>
            <JpmEmpty v-if="!contractLedgers.length" description="暂无资金流水" />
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

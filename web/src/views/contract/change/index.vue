<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useAuthStore } from '@/store/modules/auth';
import {
  approveContractChangeApi,
  createContractChangeApi,
  fetchContractChangesApi,
  fetchContractsApi,
  rejectContractChangeApi,
  type ContractChangeVO,
  type ContractVO
} from '@/service/api/fundGuard';
import { fetchWfInstanceByBizApi, type WfInstanceDetailVO } from '@/service/api/campus';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'contract_change' });

const router = useRouter();
const fgStore = useFundGuardStore();
const authStore = useAuthStore();

const loading = ref(false);
const changes = ref<ContractChangeVO[]>([]);
const contracts = ref<ContractVO[]>([]);

const search = reactive({ contractNo: '', reason: '', status: null as string | null });

const createVisible = ref(false);
const createSubmitting = ref(false);
const form = reactive({
  contractId: null as number | null,
  changeType: 'VISA' as 'VISA' | 'SUPPLEMENT' | 'DEDUCT',
  changeAmount: 150000,
  isPriceVisa: true,
  needAuditConfirm: true,
  startWorkflow: true,
  reason: '现场工程量复核调整'
});

const tierTip = computed(() => {
  const amt = Math.abs(Number(form.changeAmount || 0));
  if (amt < 100000) {
    return {
      level: '一档（< 10万元）',
      route: '审计/投控测算 → 基建处审核',
      type: 'info' as const
    };
  }
  if (amt < 500000) {
    return {
      level: '二档（10万 ~ 50万元）',
      route: '审计/投控测算 → 基建处 + 财务处并行会签',
      type: 'warning' as const
    };
  }
  return {
    level: '三档（≥ 50万元）',
    route: '审计/投控测算 → 基建处 + 财务处并行会签 → 分管校领导终审',
    type: 'error' as const
  };
});

async function loadData() {
  loading.value = true;
  try {
    const [chgRes, conRes] = await Promise.all([
      fetchContractChangesApi({ page: 1, size: 200 }),
      fetchContractsApi({ page: 1, size: 200 })
    ]);
    changes.value = chgRes?.rows || [];
    contracts.value = conRes?.rows || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载变更签证列表失败');
  } finally {
    loading.value = false;
  }
}

function getContractNo(row: ContractChangeVO) {
  return row.contractNo || contracts.value.find(c => c.id === row.contractId)?.contractNo || '-';
}

function getContractName(row: ContractChangeVO) {
  return row.contractName || contracts.value.find(c => c.id === row.contractId)?.contractName || '-';
}

const rows = computed(() =>
  changes.value.filter(item => {
    if (search.contractNo && !getContractNo(item).toLowerCase().includes(search.contractNo.trim().toLowerCase())) {
      return false;
    }
    if (search.reason && !item.reason.includes(search.reason.trim())) return false;
    if (search.status && item.status !== search.status) return false;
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

const activeContractOptions = computed(() =>
  contracts.value
    .filter(c => c.status === 'ACTIVE')
    .map(c => ({ label: `${c.contractNo} · ${c.contractName}`, value: c.id }))
);

function openCreateModal() {
  form.contractId = activeContractOptions.value[0]?.value ?? null;
  form.changeType = 'VISA';
  form.changeAmount = 150000;
  form.isPriceVisa = true;
  form.needAuditConfirm = true;
  form.startWorkflow = true;
  form.reason = '现场工程量复核调整';
  createVisible.value = true;
}

function handleReset() {
  search.contractNo = '';
  search.reason = '';
  search.status = null;
}

function handleExport() {
  exportRowsToCsv(
    '合同变更签证',
    [
      '变更单号',
      '合同编号',
      '合同名称',
      '变更类型',
      '价格签证',
      '变更前(元)',
      '本次增减(元)',
      '投控测算(元)',
      '变更后(元)',
      '需审计审定',
      '申请人',
      '状态'
    ],
    rows.value.map(r => [
      r.changeNo,
      getContractNo(r),
      getContractName(r),
      TYPE_MAP[r.changeType] || r.changeType,
      r.isPriceVisa ? '是' : '否',
      r.beforeAmount,
      r.changeAmount,
      r.assessedAmount ?? '-',
      r.afterAmount,
      r.needAuditConfirm ? '是' : '否',
      r.applicant,
      STATUS_TEXT[r.status]?.text || r.status
    ])
  );
}

async function handleSubmit() {
  if (!form.contractId) {
    $jpm.$message.warning('请选择关联合同');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createContractChangeApi({
      contractId: form.contractId,
      changeType: form.changeType,
      changeAmount: Number(form.changeAmount || 0),
      isPriceVisa: form.isPriceVisa ? 1 : 0,
      needAuditConfirm: form.needAuditConfirm ? 1 : 0,
      startWorkflow: form.startWorkflow,
      reason: form.reason.trim() || '合同变更签证',
      applicant: authStore.userInfo.userName
    });
    const suffix = form.startWorkflow ? '，已启动金额分级多部门会签流程' : '';
    $jpm.$message.success(`变更单 ${res.changeNo} 提交成功${suffix}`);
    createVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '提交变更签证失败');
  } finally {
    createSubmitting.value = false;
  }
}

async function handleApprove(row: ContractChangeVO) {
  try {
    const res = await approveContractChangeApi(row.id, { approver: authStore.userInfo.userName, comment: '同意变更生效' });
    $jpm.$message.success(`变更单 ${res.changeNo} 已审批生效`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '变更审批失败');
  }
}

async function handleReject(row: ContractChangeVO) {
  try {
    const res = await rejectContractChangeApi(row.id, { approver: authStore.userInfo.userName, comment: '依据不足，退回' });
    $jpm.$message.warning(`变更单 ${res.changeNo} 已驳回`);
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '变更驳回失败');
  }
}

/* ===== 会签进度抽屉 ===== */
const wfDrawerVisible = ref(false);
const wfLoading = ref(false);
const activeChange = ref<ContractChangeVO | null>(null);
const wfDetail = ref<WfInstanceDetailVO | null>(null);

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

async function openWfDrawer(row: ContractChangeVO) {
  activeChange.value = row;
  wfDrawerVisible.value = true;
  wfLoading.value = true;
  wfDetail.value = null;
  try {
    wfDetail.value = await fetchWfInstanceByBizApi('CONTRACT_CHANGE', row.id);
  } catch (e: any) {
    $jpm.$message.warning(e?.message || '会签进度加载失败');
    wfDetail.value = null;
  } finally {
    wfLoading.value = false;
  }
}

function goTodoCenter() {
  wfDrawerVisible.value = false;
  void router.push('/todo-center');
}

const TYPE_MAP: Record<string, string> = { VISA: '现场签证', SUPPLEMENT: '变更申请/补充', DEDUCT: '核减变更' };
const STATUS_TEXT: Record<string, { text: string; color: string }> = {
  PENDING: { text: '待审批', color: '#d97706' },
  APPROVED: { text: '已生效', color: '#16a34a' },
  REJECTED: { text: '已驳回', color: '#dc2626' }
};

const columns = useDraggableColumns<ContractChangeVO>('contract_change', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '变更单号', key: 'changeNo', width: 120, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => getContractNo(r) },
  { title: '合同名称', key: 'contractName', minWidth: 185, ellipsis: { tooltip: true }, render: r => getContractName(r) },
  { title: '变更类型', key: 'changeType', width: 112, align: 'center', render: r => TYPE_MAP[r.changeType] || r.changeType },
  {
    title: '价格签证',
    key: 'isPriceVisa',
    width: 82,
    align: 'center',
    render: r =>
      h('span', { style: { color: r.isPriceVisa ? '#2b85f5' : '#9ca3af' } }, r.isPriceVisa ? '是' : '否')
  },
  { title: '变更前(元)', key: 'beforeAmount', width: 120, align: 'right', render: r => formatYuan(r.beforeAmount) },
  {
    title: '本次增减(元)',
    key: 'changeAmount',
    width: 125,
    align: 'right',
    render: r =>
      h(
        'span',
        { style: { color: r.changeAmount >= 0 ? '#16a34a' : '#dc2626' } },
        `${r.changeAmount >= 0 ? '+' : ''}${formatYuan(r.changeAmount)}`
      )
  },
  {
    title: '投控测算(元)',
    key: 'assessedAmount',
    width: 120,
    align: 'right',
    render: r => (r.assessedAmount != null ? formatYuan(r.assessedAmount) : '-')
  },
  { title: '变更后(元)', key: 'afterAmount', width: 120, align: 'right', render: r => formatYuan(r.afterAmount) },
  {
    title: '需审计审定',
    key: 'needAuditConfirm',
    width: 92,
    align: 'center',
    render: r =>
      h('span', { style: { color: r.needAuditConfirm ? '#d97706' : '#9ca3af' } }, r.needAuditConfirm ? '需审定' : '否')
  },
  { title: '申请人', key: 'applicant', width: 105, align: 'center', render: r => renderUserAvatarCell(r.applicant) },
  {
    title: '状态',
    key: 'status',
    width: 78,
    align: 'center',
    render: r => {
      const s = STATUS_TEXT[r.status] || { text: r.status, color: '#666' };
      return h('span', { style: { color: s.color } }, s.text);
    }
  },
  {
    title: '操作',
    key: 'actions',
    width: 165,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openWfDrawer(row) }, '查看会签')
      ];
      if (row.status === 'PENDING' && !row.wfInstanceId && authStore.activeRoleCode === 'ADMIN') {
        links.push(
          h('a', { class: 'text-#16a34a cursor-pointer hover:underline', onClick: () => handleApprove(row) }, '通过'),
          h('a', { class: 'text-#dc2626 cursor-pointer hover:underline', onClick: () => handleReject(row) }, '驳回')
        );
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
        <span class="filter-label">合同编号：</span>
        <JpmInput v-model:value="search.contractNo" placeholder="请输入" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">变更依据：</span>
        <JpmInput v-model:value="search.reason" placeholder="请输入" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">审批状态：</span>
        <JpmSelect
          v-model:value="search.status"
          :options="[
            { label: '待审批', value: 'PENDING' },
            { label: '已生效', value: 'APPROVED' },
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
      :scroll-x="1700"
    />

    <JpmModal v-model:show="createVisible" preset="card" title="新增变更申请 / 现场签证" class="w-600px">
      <JpmAlert :type="tierTip.type" :bordered="false" class="mb-14px">
        <div class="text-12.5px leading-relaxed">
          <div class="font-600">当前金额命中分级会签路线【{{ tierTip.level }}】：{{ tierTip.route }}</div>
          <div class="text-12px opacity-85 mt-4px">
            分级规则：&lt;10万（审计测算 → 基建处审核）｜ 10~50万（审计测算 → 基建+财务并行会签）｜ ≥50万（加走分管校领导终审）
          </div>
        </div>
      </JpmAlert>

      <JpmForm label-placement="left" :label-width="112">
        <JpmFormItem label="关联合同">
          <JpmSelect v-model:value="form.contractId" :options="activeContractOptions" filterable />
        </JpmFormItem>
        <JpmFormItem label="变更类型">
          <JpmSelect
            v-model:value="form.changeType"
            :options="[
              { label: '现场签证（增补）', value: 'VISA' },
              { label: '变更申请 / 补充协议（增补）', value: 'SUPPLEMENT' },
              { label: '核减变更（扣减）', value: 'DEDUCT' }
            ]"
          />
        </JpmFormItem>
        <JpmFormItem label="变更金额(元)">
          <JpmInputNumber v-model:value="form.changeAmount" :min="1" :step="50000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="涉及价格签证">
          <div class="flex items-center gap-10px">
            <JpmSwitch v-model:value="form.isPriceVisa" />
            <span class="text-12px text-#6b7280">涉及材料调差或新增综合单价时开启</span>
          </div>
        </JpmFormItem>
        <JpmFormItem label="需审计审定">
          <div class="flex items-center gap-10px">
            <JpmSwitch v-model:value="form.needAuditConfirm" />
            <span class="text-12px text-#6b7280">由审计/投控处复核测算金额并出具意见</span>
          </div>
        </JpmFormItem>
        <JpmFormItem label="审批流转">
          <span class="text-12.5px text-#4b5563">提交后由服务端按金额档位自动拉起多部门分级会签（不可跳过）</span>
        </JpmFormItem>
        <JpmFormItem label="变更依据">
          <JpmInput v-model:value="form.reason" type="textarea" :rows="3" placeholder="请输入变更原因与现场签证依据" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleSubmit">提交申请</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 会签进度抽屉 -->
    <JpmDrawer v-model:show="wfDrawerVisible" :width="600">
      <JpmDrawerContent :title="`变更会签进度 - ${activeChange?.changeNo || ''}`" closable>
        <JpmSpin :show="wfLoading">
          <div v-if="activeChange" class="flex flex-col gap-14px">
            <JpmDescriptions :column="2" bordered size="small">
              <JpmDescriptionsItem label="关联合同" :span="2">{{ getContractNo(activeChange) }} · {{ getContractName(activeChange) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="变更类型">{{ TYPE_MAP[activeChange.changeType] || activeChange.changeType }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="价格签证 / 审计审定">{{ activeChange.isPriceVisa ? '是' : '否' }} / {{ activeChange.needAuditConfirm ? '需审定' : '否' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="本次增减">¥{{ formatYuan(activeChange.changeAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="投控测算金额">{{ activeChange.assessedAmount != null ? `¥${formatYuan(activeChange.assessedAmount)}` : '待测算' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="变更依据" :span="2">{{ activeChange.reason }}</JpmDescriptionsItem>
            </JpmDescriptions>

            <JpmDivider>会签流转记录</JpmDivider>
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
            <JpmEmpty v-else description="该变更单未关联多部门会签流程" />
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

<script setup lang="ts">
/**
 * 合同资金汇总（精简主从联动版）
 * 去除 3 层冗余搜索卡片与横向溢出，采用：
 *   上方：项目资金统计（点击行/查看合同即联动下方）
 *   下方：单卡双页签（关联项目合同 | 关联支付明细），信息密度克制清晰、零裁切
 */
import { computed, h, onMounted, reactive, ref } from 'vue';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { formatWan, formatYuan } from '@/utils/common';
import type { DemoContract, DemoPaymentApply, DemoProject } from '@/mock/fundGuardData';

defineOptions({ name: 'pay_contract-total' });

const fgStore = useFundGuardStore();
const projectStore = useProjectStore();

const projectSearch = reactive({ keyword: '', managerName: '' });
const selectedProjectId = ref<number | null>(1);
const selectedContractId = ref<number | null>(null);
const detailTab = ref<'contracts' | 'payments'>('contracts');

const filteredProjects = computed(() =>
  fgStore.projects.filter(p => {
    if (projectStore.currentProjectId && p.id !== projectStore.currentProjectId) return false;
    const kw = projectSearch.keyword.trim().toLowerCase();
    if (kw && !p.projectCode.toLowerCase().includes(kw) && !p.projectName.toLowerCase().includes(kw)) return false;
    if (projectSearch.managerName && !p.managerName.includes(projectSearch.managerName.trim())) return false;
    return true;
  })
);

const filteredContracts = computed(() =>
  fgStore.contracts.filter(c => {
    if (selectedProjectId.value && c.projectId !== selectedProjectId.value) return false;
    return true;
  })
);

const filteredPayments = computed(() =>
  fgStore.payments.filter(p => {
    if (selectedContractId.value) return p.contractId === selectedContractId.value;
    if (selectedProjectId.value) return p.projectId === selectedProjectId.value;
    return true;
  })
);

function selectProject(id: number | null) {
  selectedProjectId.value = id;
  selectedContractId.value = null;
  detailTab.value = 'contracts';
}

function drillToPayments(contract: DemoContract) {
  selectedProjectId.value = contract.projectId;
  selectedContractId.value = contract.id;
  detailTab.value = 'payments';
}

const currentProjectLabel = computed(() =>
  selectedProjectId.value ? fgStore.getProjectName(selectedProjectId.value) : '全部项目'
);

const currentContractLabel = computed(() => {
  if (!selectedContractId.value) return '';
  const c = fgStore.contracts.find(item => item.id === selectedContractId.value);
  return c ? `${c.contractNo} ${c.contractName}` : '';
});

const projectColumns = useDraggableColumns<DemoProject>('pay_contract_total_projects', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '项目编号', key: 'projectCode', width: 130 },
  { title: '项目名称', key: 'projectName', minWidth: 180 },
  { title: '负责人', key: 'managerName', width: 92, align: 'center' },
  { title: '总概算(万)', key: 'budgetAmount', width: 120, align: 'right', render: r => formatWan(r.budgetAmount) },
  { title: '已签合同(万)', key: 'contractedAmount', width: 125, align: 'right', render: r => formatWan(r.contractedAmount) },
  { title: '累计已付(万)', key: 'paidAmount', width: 125, align: 'right', render: r => formatWan(r.paidAmount) },
  {
    title: '在途冻结(万)',
    key: 'frozen',
    width: 120,
    align: 'right',
    render: r => {
      const frozen = fgStore.contracts
        .filter(c => c.projectId === r.id)
        .reduce((sum, c) => sum + c.frozenAmount, 0);
      return formatWan(frozen);
    }
  },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    align: 'center',
    render(row) {
      const isSelected = selectedProjectId.value === row.id;
      return h(
        'a',
        {
          class: isSelected
            ? 'text-#2563eb font-600 cursor-pointer'
            : 'text-#4b5563 cursor-pointer hover:text-#2563eb',
          onClick: () => selectProject(row.id)
        },
        isSelected ? '当前选中' : '查看合同'
      );
    }
  }
]);

const contractColumns = useDraggableColumns<DemoContract>('pay_contract_total_contracts', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '合同编号', key: 'contractNo', width: 120 },
  { title: '合同名称', key: 'contractName', minWidth: 190, ellipsis: { tooltip: true } },
  {
    title: '乙方单位',
    key: 'counterpartyId',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: r => fgStore.getCounterpartyName(r.counterpartyId)
  },
  { title: '合同现价(元)', key: 'currentAmount', width: 132, align: 'right', render: r => formatYuan(r.currentAmount) },
  { title: '已付(元)', key: 'paidAmount', width: 120, align: 'right', render: r => formatYuan(r.paidAmount) },
  { title: '冻结(元)', key: 'frozenAmount', width: 115, align: 'right', render: r => formatYuan(r.frozenAmount) },
  { title: '上限', key: 'maxPayRatio', width: 72, align: 'center', render: r => `${r.maxPayRatio}%` },
  {
    title: '状态',
    key: 'status',
    width: 78,
    align: 'center',
    render: r =>
      h('span', { style: { color: r.status === 'ACTIVE' ? '#16a34a' : '#d97706' } }, r.status === 'ACTIVE' ? '执行中' : '草稿')
  },
  {
    title: '操作',
    key: 'actions',
    width: 100,
    align: 'center',
    render(row) {
      return h(
        'a',
        {
          class: 'text-#2563eb cursor-pointer hover:underline',
          onClick: () => drillToPayments(row)
        },
        '支付明细'
      );
    }
  }
]);

const STAGE_LABEL: Record<string, string> = {
  ADVANCE: '预付款',
  PROGRESS: '进度款',
  SETTLEMENT: '结算款',
  RETENTION: '质保金'
};

const PAY_STATUS_TEXT: Record<string, { label: string; color: string }> = {
  PENDING: { label: '审批中', color: '#d97706' },
  APPROVED: { label: '待拨付', color: '#2563eb' },
  PAID: { label: '已支付', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  WITHDRAWN: { label: '已撤回', color: '#9ca3af' }
};

const payColumns = useDraggableColumns<DemoPaymentApply>('pay_contract_total_payments', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '付款单号', key: 'paymentNo', width: 120 },
  { title: '合同编号', key: 'contractNo', width: 120 },
  { title: '付款内容', key: 'title', minWidth: 200, ellipsis: { tooltip: true } },
  { title: '款项类型', key: 'payStage', width: 90, align: 'center', render: r => STAGE_LABEL[r.payStage] || r.payStage },
  { title: '申请金额(元)', key: 'applyAmount', width: 130, align: 'right', render: r => formatYuan(r.applyAmount) },
  { title: '发票号', key: 'invoiceNo', width: 118, render: r => r.invoiceNo || '-' },
  { title: '凭证号', key: 'voucherNo', width: 128, render: r => r.voucherNo || '-' },
  {
    title: '状态',
    key: 'status',
    width: 82,
    align: 'center',
    render(r) {
      const cfg = PAY_STATUS_TEXT[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color } }, cfg.label);
    }
  }
]);

onMounted(() => {
  void fgStore.syncFromBackend();
});
</script>

<template>
  <div class="flex flex-col gap-16px">
    <!-- 上半区：项目资金统计 -->
    <JpmCard :bordered="false" class="clean-card">
      <div class="section-head">
        <div class="flex items-center gap-16px flex-wrap">
          <span class="section-title">项目资金统计</span>
          <div class="flex items-center gap-8px">
            <JpmInput
              v-model:value="projectSearch.keyword"
              placeholder="项目编号 / 名称"
              size="small"
              clearable
              class="w-200px"
            />
            <JpmInput
              v-model:value="projectSearch.managerName"
              placeholder="负责人"
              size="small"
              clearable
              class="w-120px"
            />
            <JpmButton
              size="small"
              @click="
                projectSearch.keyword = '';
                projectSearch.managerName = '';
              "
            >
              重置
            </JpmButton>
          </div>
        </div>
        <span class="text-12px text-#6b7280">点击右侧「查看合同」联动下方明细</span>
      </div>

      <NDataTable
        :columns="projectColumns"
        :data="filteredProjects"
        :bordered="true"
        :single-line="false"
        size="medium"
      />
    </JpmCard>

    <!-- 下半区：统一明细卡（合同列表 / 支付明细 切换，彻底告别三层臃肿堆叠） -->
    <JpmCard :bordered="false" class="clean-card">
      <div class="detail-bar">
        <JpmTabs v-model:value="detailTab" type="line" size="small" class="detail-tabs">
          <JpmTabPane name="contracts" :tab="`项目合同（${filteredContracts.length}）`" />
          <JpmTabPane name="payments" :tab="`支付明细（${filteredPayments.length}）`" />
        </JpmTabs>

        <div class="flex items-center gap-10px text-12.5px text-#6b7280">
          <span>
            筛选范围：<strong class="text-#1f2937 font-500">{{ currentProjectLabel }}</strong>
            <template v-if="currentContractLabel">
              <span class="mx-4px">/</span>
              <strong class="text-#2563eb font-500">{{ currentContractLabel }}</strong>
            </template>
          </span>
          <a
            v-if="selectedProjectId || selectedContractId"
            class="text-#2563eb cursor-pointer hover:underline"
            @click="selectProject(null)"
          >
            查看全部
          </a>
        </div>
      </div>

      <NDataTable
        v-if="detailTab === 'contracts'"
        :columns="contractColumns"
        :data="filteredContracts"
        :bordered="true"
        :single-line="false"
        size="medium"
      />
      <NDataTable
        v-else
        :columns="payColumns"
        :data="filteredPayments"
        :bordered="true"
        :single-line="false"
        size="medium"
      />
    </JpmCard>
  </div>
</template>

<style scoped>
.clean-card {
  border-radius: 8px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.section-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2937;
}
.detail-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}
.detail-tabs {
  width: auto;
}
.detail-tabs :deep(.n-tabs-pane-wrapper) {
  display: none;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f8f9fb;
  color: #374151;
  font-weight: 600;
}
</style>

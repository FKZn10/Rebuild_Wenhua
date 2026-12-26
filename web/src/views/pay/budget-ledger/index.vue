<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import {
  fetchBudgetDetailsApi,
  fetchBudgetLedgerApi,
  type BudgetDetailVO,
  type BudgetLedgerRowVO
} from '@/service/api/campus';
import type { ContractVO, PaymentApplyVO } from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan } from '@/utils/common';

defineOptions({ name: 'pay_budget-ledger' });

const loading = ref(false);
const list = ref<BudgetLedgerRowVO[]>([]);

const search = reactive({
  fundYear: null as number | null,
  fundSource: null as string | null,
  keyword: ''
});

const FUND_SOURCE_MAP: Record<string, string> = {
  FISCAL: '财政拨款',
  SELF_FUNDED: '学校自筹'
};

const PAY_STAGE_MAP: Record<string, string> = {
  ADVANCE: '预付款',
  PROGRESS: '进度款',
  SETTLEMENT: '结算款',
  RETENTION: '质保金'
};

const PAY_STATUS_MAP: Record<string, { label: string; color: string }> = {
  PENDING: { label: '审批中', color: '#d97706' },
  APPROVED: { label: '待拨付', color: '#2b85f5' },
  PAID: { label: '已支付', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  WITHDRAWN: { label: '已撤回', color: '#9ca3af' }
};

const yearOptions = computed(() => {
  const years = new Set<number>([2024, 2025, 2026, 2027]);
  list.value.forEach(item => {
    if (item.fundYear) years.add(item.fundYear);
  });
  return Array.from(years)
    .sort((a, b) => b - a)
    .map(y => ({ label: `${y} 年`, value: y }));
});

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

const rows = computed(() =>
  list.value.filter(item => {
    if (search.fundYear && item.fundYear !== search.fundYear) return false;
    if (search.fundSource && item.fundSource !== search.fundSource) return false;
    if (search.keyword.trim()) {
      const kw = search.keyword.trim().toLowerCase();
      const matched =
        (item.fundCode || '').toLowerCase().includes(kw) ||
        (item.fundName || '').toLowerCase().includes(kw) ||
        item.projectName.toLowerCase().includes(kw) ||
        item.projectCode.toLowerCase().includes(kw) ||
        (item.buildingName || '').toLowerCase().includes(kw);
      if (!matched) return false;
    }
    return true;
  })
);

async function loadData() {
  loading.value = true;
  try {
    list.value = (await fetchBudgetLedgerApi()) || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载经费台账失败');
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  search.fundYear = null;
  search.fundSource = null;
  search.keyword = '';
}

function handleExport() {
  exportRowsToCsv(
    '基建修缮经费台账',
    [
      '年度',
      '经费编号',
      '经费名称',
      '所属项目',
      '楼栋',
      '资金来源',
      '批复金额(元)',
      '已签合同(元)',
      '已申请(元)',
      '在途冻结(元)',
      '累计实付(元)',
      '剩余预算(元)'
    ],
    rows.value.map(r => [
      r.fundYear,
      r.fundCode || '-',
      r.fundName || '-',
      r.projectName,
      r.buildingName || '-',
      FUND_SOURCE_MAP[r.fundSource] || r.fundSource,
      r.budgetAmount,
      r.contractedAmount,
      r.appliedAmount,
      r.frozenAmount,
      r.paidAmount,
      r.remainingBudget
    ])
  );
}

/* ===== 下钻明细抽屉 ===== */
const detailVisible = ref(false);
const detailLoading = ref(false);
const detailData = ref<BudgetDetailVO | null>(null);

async function openDrilldown(row: BudgetLedgerRowVO) {
  detailVisible.value = true;
  detailLoading.value = true;
  detailData.value = null;
  try {
    detailData.value = await fetchBudgetDetailsApi(row.projectId);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载经费明细失败');
  } finally {
    detailLoading.value = false;
  }
}

const detailContractCols = useDraggableColumns<ContractVO>('budget_detail_contracts', [
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center' },
  { title: '合同名称', key: 'contractName', minWidth: 180, ellipsis: { tooltip: true } },
  { title: '乙方单位', key: 'counterpartyName', minWidth: 150, ellipsis: { tooltip: true }, render: r => r.counterpartyName || '-' },
  { title: '合同现价(元)', key: 'currentAmount', width: 120, align: 'right', render: r => formatYuan(r.currentAmount) },
  { title: '已付(元)', key: 'paidAmount', width: 110, align: 'right', render: r => formatYuan(r.paidAmount) },
  { title: '冻结(元)', key: 'frozenAmount', width: 105, align: 'right', render: r => formatYuan(r.frozenAmount) }
]);

const detailPaymentCols = useDraggableColumns<PaymentApplyVO>('budget_detail_payments', [
  { title: '付款单号', key: 'applyNo', width: 120, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 115, align: 'center', render: r => r.contractNo || '-' },
  { title: '款项类型', key: 'payStage', width: 80, align: 'center', render: r => PAY_STAGE_MAP[r.payStage] || r.payStage },
  { title: '申请金额(元)', key: 'applyAmount', width: 115, align: 'right', render: r => formatYuan(r.applyAmount) },
  { title: '核定金额(元)', key: 'approvedAmount', width: 115, align: 'right', render: r => (r.approvedAmount != null ? formatYuan(r.approvedAmount) : '-') },
  { title: '凭证号', key: 'voucherNo', width: 125, align: 'center', render: r => r.voucherNo || '-' },
  { title: '拨付时间', key: 'paidAt', width: 145, align: 'center', render: r => (r.paidAt || '-').slice(0, 16) },
  {
    title: '状态',
    key: 'status',
    width: 78,
    align: 'center',
    render: r => {
      const cfg = PAY_STATUS_MAP[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '12.5px' } }, cfg.label);
    }
  }
]);

const columns = useDraggableColumns<BudgetLedgerRowVO>('pay_budget_ledger', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '年度', key: 'fundYear', width: 74, align: 'center' },
  { title: '经费编号', key: 'fundCode', width: 125, align: 'center', render: r => r.fundCode || '-' },
  { title: '经费名称', key: 'fundName', minWidth: 165, ellipsis: { tooltip: true }, render: r => r.fundName || '-' },
  { title: '所属项目', key: 'projectName', minWidth: 175, ellipsis: { tooltip: true } },
  { title: '楼栋', key: 'buildingName', width: 130, ellipsis: { tooltip: true }, render: r => r.buildingName || '-' },
  {
    title: '资金来源',
    key: 'fundSource',
    width: 92,
    align: 'center',
    render: r => FUND_SOURCE_MAP[r.fundSource] || r.fundSource || '-'
  },
  { title: '批复金额(元)', key: 'budgetAmount', width: 125, align: 'right', render: r => formatYuan(r.budgetAmount) },
  { title: '已签合同(元)', key: 'contractedAmount', width: 125, align: 'right', render: r => formatYuan(r.contractedAmount) },
  { title: '已申请(元)', key: 'appliedAmount', width: 120, align: 'right', render: r => formatYuan(r.appliedAmount) },
  { title: '在途冻结(元)', key: 'frozenAmount', width: 120, align: 'right', render: r => formatYuan(r.frozenAmount) },
  {
    title: '累计实付(元)',
    key: 'paidAmount',
    width: 128,
    align: 'right',
    render: r =>
      h(
        'a',
        {
          class: 'text-#2b85f5 font-600 cursor-pointer hover:underline',
          title: '点击查看全部合同与支付明细',
          onClick: () => openDrilldown(r)
        },
        formatYuan(r.paidAmount)
      )
  },
  {
    title: '剩余预算(元)',
    key: 'remainingBudget',
    width: 128,
    align: 'right',
    render: r =>
      h(
        'span',
        { style: { color: r.remainingBudget < 0 ? '#dc2626' : '#16a34a', fontWeight: 500 } },
        formatYuan(r.remainingBudget)
      )
  },
  {
    title: '操作',
    key: 'actions',
    width: 82,
    align: 'center',
    fixed: 'right',
    render: row =>
      h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline text-13px', onClick: () => openDrilldown(row) }, '明细')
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
        <span class="filter-label">预算年度：</span>
        <JpmSelect
          v-model:value="search.fundYear"
          :options="yearOptions"
          placeholder="全部年度"
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">资金来源：</span>
        <JpmSelect
          v-model:value="search.fundSource"
          :options="[
            { label: '财政拨款', value: 'FISCAL' },
            { label: '学校自筹', value: 'SELF_FUNDED' }
          ]"
          placeholder="请选择"
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">关键词：</span>
        <JpmInput v-model:value="search.keyword" placeholder="经费编号 / 名称 / 项目 / 楼栋" clearable />
      </div>
    </div>

    <div class="toolbar-row">
      <JpmButton type="primary" size="small" :loading="loading" @click="loadData">
        <template #icon><SvgIcon icon="mdi:magnify" /></template>
        查询
      </JpmButton>
      <JpmButton size="small" @click="handleReset">重置</JpmButton>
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
      :scroll-x="1760"
    />

    <!-- 经费使用下钻抽屉 -->
    <JpmDrawer v-model:show="detailVisible" :width="860">
      <JpmDrawerContent :title="`经费使用明细 - ${detailData?.summary.projectName || ''}`" closable>
        <JpmSpin :show="detailLoading">
          <div v-if="detailData" class="flex flex-col gap-16px">
            <JpmDescriptions :column="3" bordered size="small">
              <JpmDescriptionsItem label="经费编号">{{ detailData.summary.fundCode || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="经费名称">{{ detailData.summary.fundName || '-' }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="资金来源">{{ FUND_SOURCE_MAP[detailData.summary.fundSource] || detailData.summary.fundSource }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="批复金额">¥{{ formatYuan(detailData.summary.budgetAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="已签合同">¥{{ formatYuan(detailData.summary.contractedAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="累计实付">¥{{ formatYuan(detailData.summary.paidAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="在途冻结">¥{{ formatYuan(detailData.summary.frozenAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="已申请总额">¥{{ formatYuan(detailData.summary.appliedAmount) }}</JpmDescriptionsItem>
              <JpmDescriptionsItem label="剩余预算">¥{{ formatYuan(detailData.summary.remainingBudget) }}</JpmDescriptionsItem>
            </JpmDescriptions>

            <div>
              <div class="section-title">项目关联合同（{{ detailData.contracts.length }} 份）</div>
              <NDataTable
                :columns="detailContractCols"
                :data="detailData.contracts"
                :bordered="true"
                :single-line="false"
                size="small"
              />
            </div>

            <div>
              <div class="section-title">全部支付申请与实付凭证（{{ detailData.payments.length }} 笔）</div>
              <NDataTable
                :columns="detailPaymentCols"
                :data="detailData.payments"
                :bordered="true"
                :single-line="false"
                size="small"
              />
            </div>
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
.section-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 8px;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f7f8fa;
  color: #333;
  font-weight: 600;
}
</style>

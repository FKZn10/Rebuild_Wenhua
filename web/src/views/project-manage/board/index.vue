<script lang="ts" setup>
import { computed, h, onMounted, ref, watch } from 'vue';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useProjectStore } from '@/store/modules/project';
import {
  fetchProjectBoardApi,
  type CompletionAcceptanceVO,
  type ProcurementVO,
  type ProjectBoardVO,
  type ProjectSettlementVO,
  type RepairReportVO,
  type SiteEntryVO,
  type SitePermitVO
} from '@/service/api/campus';
import {
  fetchProjectsApi,
  type ContractChangeVO,
  type ContractVO,
  type CounterpartyVO,
  type PaymentApplyVO,
  type ProjectSummaryVO
} from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'project-manage_board' });

const projectStore = useProjectStore();

const loadingProjects = ref(false);
const loadingBoard = ref(false);
const projects = ref<ProjectSummaryVO[]>([]);
const selectedProjectId = ref<number | null>(null);
const board = ref<ProjectBoardVO | null>(null);
const activeTab = ref('overview');

const projectOptions = computed(() =>
  projects.value.map(p => ({
    label: `${p.projectCode} · ${p.projectName}`,
    value: p.id
  }))
);

async function loadProjects() {
  loadingProjects.value = true;
  try {
    const res = await fetchProjectsApi({ page: 1, size: 200 });
    projects.value = res?.rows || [];
    if (!selectedProjectId.value) {
      const preferred = projectStore.currentProjectId;
      selectedProjectId.value =
        projects.value.find(p => p.id === preferred)?.id ?? projects.value[0]?.id ?? null;
    }
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载项目列表失败');
  } finally {
    loadingProjects.value = false;
  }
}

async function loadBoard(projectId: number | null) {
  if (!projectId) {
    board.value = null;
    return;
  }
  loadingBoard.value = true;
  try {
    board.value = await fetchProjectBoardApi(projectId);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载项目看板数据失败');
    board.value = null;
  } finally {
    loadingBoard.value = false;
  }
}

watch(selectedProjectId, id => {
  void loadBoard(id);
});

const FUND_SOURCE_MAP: Record<string, string> = {
  FISCAL: '财政拨款',
  SELF_FUNDED: '学校自筹'
};

const ROUTE_MAP: Record<string, string> = {
  PENDING_TRIAGE: '待分流',
  WARRANTY: '保修返修',
  MINOR_REPAIR: '零星维修',
  FORMAL_PROJECT: '正式立项'
};

const PROC_METHOD_MAP: Record<string, string> = {
  OPEN_TENDER: '公开招标',
  COMPETITIVE_NEGOTIATION: '竞争性磋商',
  FRAMEWORK: '框架协议',
  DIRECT: '直接采购'
};

const PERMIT_TYPE_MAP: Record<string, string> = {
  START_WORK: '开工许可',
  HOT_WORK: '动火作业',
  TEMP_POWER_WATER: '临水临电'
};

const PAY_STAGE_MAP: Record<string, string> = {
  ADVANCE: '预付款',
  PROGRESS: '进度款',
  SETTLEMENT: '结算款',
  RETENTION: '质保金'
};

const PARTY_TYPE_MAP: Record<string, string> = {
  CONTRACTOR: '施工单位',
  SUPPLIER: '材料供应',
  SUPERVISOR: '监理单位',
  DESIGN: '设计单位'
};

const counterpartyColumns = useDraggableColumns<CounterpartyVO>('board_counterparties', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '参建单位', key: 'companyName', minWidth: 190, ellipsis: { tooltip: true } },
  { title: '类别', key: 'partyType', width: 95, align: 'center', render: r => PARTY_TYPE_MAP[r.partyType] || r.partyType },
  { title: '统一社会信用代码', key: 'creditCode', width: 185, align: 'center' },
  { title: '联系人', key: 'contactName', width: 105, align: 'center', render: r => renderUserAvatarCell(r.contactName) },
  { title: '联系电话', key: 'contactPhone', width: 130, align: 'center', render: r => r.contactPhone || '-' }
]);

const repairColumns = useDraggableColumns<RepairReportVO>('board_repairs', [
  { title: '申报编号', key: 'reportNo', width: 125, align: 'center' },
  { title: '修缮事项', key: 'title', minWidth: 180, ellipsis: { tooltip: true } },
  { title: '楼栋', key: 'buildingName', width: 135 },
  { title: '报修部门', key: 'reporterDept', width: 115 },
  { title: '预估金额(元)', key: 'estimatedAmount', width: 120, align: 'right', render: r => formatYuan(r.estimatedAmount) },
  { title: '分流路径', key: 'routeType', width: 95, align: 'center', render: r => ROUTE_MAP[r.routeType] || r.routeType },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const procurementColumns = useDraggableColumns<ProcurementVO>('board_procurements', [
  { title: '采购编号', key: 'procNo', width: 125, align: 'center' },
  { title: '采购事项', key: 'title', minWidth: 190, ellipsis: { tooltip: true } },
  { title: '采购方式', key: 'procMethod', width: 105, align: 'center', render: r => PROC_METHOD_MAP[r.procMethod] || r.procMethod },
  { title: '成交单位', key: 'winnerName', minWidth: 160, ellipsis: { tooltip: true }, render: r => r.winnerName || '-' },
  { title: '成交金额(元)', key: 'dealAmount', width: 125, align: 'right', render: r => formatYuan(r.dealAmount) },
  { title: '成交日期', key: 'dealDate', width: 110, align: 'center' },
  { title: '依据文号', key: 'docRef', width: 140, ellipsis: { tooltip: true }, render: r => r.docRef || '-' }
]);

const contractColumns = useDraggableColumns<ContractVO>('board_contracts', [
  { title: '合同编号', key: 'contractNo', width: 125, align: 'center' },
  { title: '合同名称', key: 'contractName', minWidth: 200, ellipsis: { tooltip: true } },
  {
    title: '类型',
    key: 'parentContractId',
    width: 85,
    align: 'center',
    render: r => (r.parentContractId ? '补充协议' : '主合同')
  },
  { title: '乙方单位', key: 'counterpartyName', minWidth: 160, ellipsis: { tooltip: true }, render: r => r.counterpartyName || '-' },
  { title: '合同现价(元)', key: 'currentAmount', width: 125, align: 'right', render: r => formatYuan(r.currentAmount) },
  { title: '已付(元)', key: 'paidAmount', width: 115, align: 'right', render: r => formatYuan(r.paidAmount) },
  { title: '冻结(元)', key: 'frozenAmount', width: 110, align: 'right', render: r => formatYuan(r.frozenAmount) },
  { title: '状态', key: 'status', width: 80, align: 'center', render: r => (r.status === 'ACTIVE' ? '执行中' : r.status) }
]);

const changeColumns = useDraggableColumns<ContractChangeVO>('board_changes', [
  { title: '变更单号', key: 'changeNo', width: 125, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => r.contractNo || '-' },
  { title: '变更类型', key: 'changeType', width: 95, align: 'center' },
  {
    title: '增减金额(元)',
    key: 'changeAmount',
    width: 125,
    align: 'right',
    render: r =>
      h('span', { style: { color: r.changeAmount >= 0 ? '#16a34a' : '#dc2626' } }, `${r.changeAmount >= 0 ? '+' : ''}${formatYuan(r.changeAmount)}`)
  },
  { title: '投控测算(元)', key: 'assessedAmount', width: 120, align: 'right', render: r => (r.assessedAmount != null ? formatYuan(r.assessedAmount) : '-') },
  { title: '变更依据', key: 'reason', minWidth: 180, ellipsis: { tooltip: true } },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const paymentColumns = useDraggableColumns<PaymentApplyVO>('board_payments', [
  { title: '付款单号', key: 'applyNo', width: 125, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => r.contractNo || '-' },
  { title: '款项类型', key: 'payStage', width: 85, align: 'center', render: r => PAY_STAGE_MAP[r.payStage] || r.payStage },
  { title: '资金来源', key: 'fundSource', width: 92, align: 'center', render: r => FUND_SOURCE_MAP[r.fundSource || ''] || r.fundSource || '-' },
  { title: '申请金额(元)', key: 'applyAmount', width: 120, align: 'right', render: r => formatYuan(r.applyAmount) },
  { title: '核定金额(元)', key: 'approvedAmount', width: 120, align: 'right', render: r => (r.approvedAmount != null ? formatYuan(r.approvedAmount) : '-') },
  { title: '凭证号', key: 'voucherNo', width: 125, align: 'center', render: r => r.voucherNo || '-' },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const entryColumns = useDraggableColumns<SiteEntryVO>('board_site_entries', [
  { title: '报备单号', key: 'applyNo', width: 125, align: 'center' },
  { title: '施工单位', key: 'contractorName', minWidth: 160, ellipsis: { tooltip: true } },
  { title: '作业部位', key: 'workLocation', minWidth: 150, ellipsis: { tooltip: true } },
  { title: '计划工期', key: 'planPeriod', width: 150, align: 'center' },
  { title: '现场负责人', key: 'siteLeader', width: 105, align: 'center' },
  { title: '进场人数', key: 'workers', width: 85, align: 'center', render: r => `${r.workers?.length || 0} 人` },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const permitColumns = useDraggableColumns<SitePermitVO>('board_site_permits', [
  { title: '许可编号', key: 'permitNo', width: 125, align: 'center' },
  { title: '许可类别', key: 'permitType', width: 100, align: 'center', render: r => PERMIT_TYPE_MAP[r.permitType] || r.permitType },
  { title: '申请单位', key: 'applyUnit', minWidth: 150, ellipsis: { tooltip: true } },
  { title: '作业地点', key: 'location', minWidth: 150, ellipsis: { tooltip: true } },
  { title: '计划开始', key: 'planStart', width: 112, align: 'center' },
  { title: '负责人', key: 'leaderName', width: 95, align: 'center' },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const acceptanceColumns = useDraggableColumns<CompletionAcceptanceVO>('board_acceptances', [
  { title: '验收单号', key: 'acceptanceNo', width: 125, align: 'center' },
  { title: '关联合同', key: 'contractNo', width: 130, align: 'center', render: r => r.contractNo || '-' },
  { title: '验收日期', key: 'acceptanceDate', width: 110, align: 'center' },
  { title: '验收范围', key: 'scopeSummary', minWidth: 190, ellipsis: { tooltip: true } },
  { title: '结论', key: 'conclusion', width: 85, align: 'center' },
  { title: '隐患闭环', key: 'hazardClosed', width: 88, align: 'center', render: r => (r.hazardClosed ? '已闭环' : '待整改') },
  { title: '状态', key: 'status', width: 85, align: 'center' }
]);

const settlementColumns = useDraggableColumns<ProjectSettlementVO>('board_settlements', [
  { title: '结算单号', key: 'settlementNo', width: 125, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center', render: r => r.contractNo || '-' },
  { title: '送审造价(元)', key: 'submittedAmount', width: 125, align: 'right', render: r => formatYuan(r.submittedAmount) },
  { title: '初审造价(元)', key: 'prelimAmount', width: 125, align: 'right', render: r => (r.prelimAmount != null ? formatYuan(r.prelimAmount) : '-') },
  { title: '审定造价(元)', key: 'approvedAmount', width: 125, align: 'right', render: r => (r.approvedAmount != null ? formatYuan(r.approvedAmount) : '-') },
  { title: '质保金(元)', key: 'retentionAmount', width: 115, align: 'right', render: r => formatYuan(r.retentionAmount) },
  { title: '质保到期日', key: 'retentionDueDate', width: 112, align: 'center', render: r => r.retentionDueDate || '-' },
  { title: '状态', key: 'status', width: 90, align: 'center' }
]);

onMounted(() => {
  void loadProjects();
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <!-- 顶部项目选择器 -->
    <div class="flex flex-wrap items-center justify-between gap-12px mb-14px">
      <div class="flex items-center gap-10px">
        <span class="text-13.5px font-600 text-#1f2937 whitespace-nowrap">当前看板项目：</span>
        <JpmSelect
          v-model:value="selectedProjectId"
          :options="projectOptions"
          :loading="loadingProjects"
          filterable
          placeholder="请选择基建/修缮项目"
          class="w-360px"
        />
        <JpmButton size="small" type="primary" :loading="loadingBoard" @click="loadBoard(selectedProjectId)">
          <template #icon><SvgIcon icon="mdi:refresh" /></template>
          刷新看板
        </JpmButton>
      </div>
      <div v-if="board?.project" class="flex flex-wrap items-center gap-16px text-12.5px text-#4b5563">
        <span>经费编号：<strong class="text-#1f2937">{{ board.project.fundCode || '-' }}</strong></span>
        <span>楼栋：<strong class="text-#1f2937">{{ board.project.buildingName || '-' }}</strong></span>
        <span>资金来源：<strong class="text-#1f2937">{{ FUND_SOURCE_MAP[board.project.fundSource || ''] || board.project.fundSource || '-' }}</strong></span>
        <span>负责人：<strong class="text-#1f2937">{{ board.project.managerName || '-' }}</strong></span>
      </div>
    </div>

    <JpmSpin :show="loadingBoard">
      <template v-if="board">
        <!-- 4 项项目核心指标 -->
        <div class="kpi-grid mb-16px">
          <div class="kpi-card">
            <div class="kpi-label">批复总概算(元)</div>
            <div class="kpi-value text-#1f2937">¥{{ formatYuan(board.project.budgetAmount) }}</div>
            <div class="kpi-sub">经费名称：{{ board.project.fundName || '-' }}</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">已签合同总额(元)</div>
            <div class="kpi-value text-#2b85f5">¥{{ formatYuan(board.project.contractedAmount) }}</div>
            <div class="kpi-sub">共 {{ board.contracts.length }} 份合同 · {{ board.changes.length }} 笔变更</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">累计实付金额(元)</div>
            <div class="kpi-value text-#16a34a">¥{{ formatYuan(board.project.paidAmount) }}</div>
            <div class="kpi-sub">付款申请 {{ board.payments.length }} 笔</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-label">在途审批冻结(元)</div>
            <div class="kpi-value text-#d97706">¥{{ formatYuan(board.project.frozenAmount) }}</div>
            <div class="kpi-sub">项目可用余额：¥{{ formatYuan(board.project.availableAmount) }}</div>
          </div>
        </div>

        <!-- 一页多 Tab 串联全闭环 -->
        <JpmTabs v-model:value="activeTab" type="line" animated>
          <JpmTabPane name="overview" tab="项目概况">
            <div class="flex flex-col gap-16px pt-6px">
              <JpmDescriptions :column="3" bordered size="small">
                <JpmDescriptionsItem label="项目编号">{{ board.project.projectCode }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="项目名称">{{ board.project.projectName }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="项目状态">{{ board.project.status }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="经费年度">{{ board.project.fundYear || '-' }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="经费编号">{{ board.project.fundCode || '-' }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="经费名称">{{ board.project.fundName || '-' }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="资金来源">{{ FUND_SOURCE_MAP[board.project.fundSource || ''] || board.project.fundSource || '-' }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="对应楼栋">{{ board.project.buildingName || '-' }}</JpmDescriptionsItem>
                <JpmDescriptionsItem label="项目负责人">{{ board.project.managerName }}</JpmDescriptionsItem>
              </JpmDescriptions>

              <div>
                <div class="section-title">参建单位（{{ board.counterparties.length }} 家）</div>
                <NDataTable :columns="counterpartyColumns" :data="board.counterparties" :bordered="true" :single-line="false" size="small" />
              </div>
            </div>
          </JpmTabPane>

          <JpmTabPane name="repair-proc" :tab="`修缮与采购 (${board.repairs.length + board.procurements.length})`">
            <div class="flex flex-col gap-16px pt-6px">
              <div>
                <div class="section-title">关联修缮申报（{{ board.repairs.length }} 条）</div>
                <NDataTable :columns="repairColumns" :data="board.repairs" :bordered="true" :single-line="false" size="small" />
              </div>
              <div>
                <div class="section-title">采购结果登记（{{ board.procurements.length }} 条）</div>
                <NDataTable :columns="procurementColumns" :data="board.procurements" :bordered="true" :single-line="false" size="small" />
              </div>
            </div>
          </JpmTabPane>

          <JpmTabPane name="contract-change" :tab="`合同与变更 (${board.contracts.length + board.changes.length})`">
            <div class="flex flex-col gap-16px pt-6px">
              <div>
                <div class="section-title">合同台账（{{ board.contracts.length }} 份）</div>
                <NDataTable :columns="contractColumns" :data="board.contracts" :bordered="true" :single-line="false" size="small" />
              </div>
              <div>
                <div class="section-title">合同变更与现场签证（{{ board.changes.length }} 笔）</div>
                <NDataTable :columns="changeColumns" :data="board.changes" :bordered="true" :single-line="false" size="small" />
              </div>
            </div>
          </JpmTabPane>

          <JpmTabPane name="payments" :tab="`资金支付 (${board.payments.length})`">
            <div class="pt-6px">
              <NDataTable :columns="paymentColumns" :data="board.payments" :bordered="true" :single-line="false" size="small" />
            </div>
          </JpmTabPane>

          <JpmTabPane
            name="construction"
            :tab="`施工与验收 (${board.siteEntries.length + board.sitePermits.length + board.acceptances.length})`"
          >
            <div class="flex flex-col gap-16px pt-6px">
              <div>
                <div class="section-title">人员与车辆进场报备（{{ board.siteEntries.length }} 条）</div>
                <NDataTable :columns="entryColumns" :data="board.siteEntries" :bordered="true" :single-line="false" size="small" />
              </div>
              <div>
                <div class="section-title">开工/动火/临水临电许可（{{ board.sitePermits.length }} 条）</div>
                <NDataTable :columns="permitColumns" :data="board.sitePermits" :bordered="true" :single-line="false" size="small" />
              </div>
              <div>
                <div class="section-title">竣工验收记录（{{ board.acceptances.length }} 条）</div>
                <NDataTable :columns="acceptanceColumns" :data="board.acceptances" :bordered="true" :single-line="false" size="small" />
              </div>
            </div>
          </JpmTabPane>

          <JpmTabPane name="settlements" :tab="`工程结算 (${board.settlements.length})`">
            <div class="pt-6px">
              <NDataTable :columns="settlementColumns" :data="board.settlements" :bordered="true" :single-line="false" size="small" />
            </div>
          </JpmTabPane>
        </JpmTabs>
      </template>

      <JpmEmpty v-else description="请选择项目查看全生命周期看板" class="py-48px" />
    </JpmSpin>
  </JpmCard>
</template>

<style scoped>
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(180px, 1fr));
  gap: 12px;
}
.kpi-card {
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 12px 14px;
  background-color: #fafbfc;
}
.kpi-label {
  font-size: 12.5px;
  color: #6b7280;
  margin-bottom: 6px;
}
.kpi-value {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.25;
}
.kpi-sub {
  margin-top: 6px;
  font-size: 12px;
  color: #9ca3af;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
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

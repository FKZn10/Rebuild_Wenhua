<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import dayjs from 'dayjs';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { createProcurementApi, fetchProcurementsApi, type ProcurementVO } from '@/service/api/campus';
import {
  fetchCounterpartiesApi,
  fetchProjectsApi,
  type CounterpartyVO,
  type ProjectSummaryVO
} from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'project-manage_procurement' });

const loading = ref(false);
const list = ref<ProcurementVO[]>([]);
const projects = ref<ProjectSummaryVO[]>([]);
const counterparties = ref<CounterpartyVO[]>([]);

const search = reactive({
  projectId: null as number | null,
  procMethod: null as string | null,
  keyword: ''
});

const METHOD_MAP: Record<string, string> = {
  OPEN_TENDER: '公开招标',
  COMPETITIVE_NEGOTIATION: '竞争性磋商',
  FRAMEWORK: '框架协议',
  DIRECT: '直接采购'
};

const STATUS_MAP: Record<string, { label: string; color: string }> = {
  COMPLETED: { label: '已定标待签约', color: '#d97706' },
  CONTRACTED: { label: '已签合同', color: '#16a34a' }
};

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

const projectOptions = computed(() =>
  projects.value.map(p => ({ label: `${p.projectCode} · ${p.projectName}`, value: p.id }))
);

const counterpartyOptions = computed(() =>
  counterparties.value.map(c => ({ label: c.companyName, value: c.id }))
);

function getProjectName(row: ProcurementVO) {
  return row.projectName || projects.value.find(p => p.id === row.projectId)?.projectName || '-';
}

function getWinnerName(row: ProcurementVO) {
  return row.winnerName || counterparties.value.find(c => c.id === row.winnerCounterpartyId)?.companyName || '-';
}

const rows = computed(() =>
  list.value.filter(item => {
    if (search.projectId && item.projectId !== search.projectId) return false;
    if (search.procMethod && item.procMethod !== search.procMethod) return false;
    if (search.keyword.trim()) {
      const kw = search.keyword.trim().toLowerCase();
      const matched =
        item.procNo.toLowerCase().includes(kw) ||
        item.title.toLowerCase().includes(kw) ||
        getWinnerName(item).toLowerCase().includes(kw) ||
        (item.docRef || '').toLowerCase().includes(kw);
      if (!matched) return false;
    }
    return true;
  })
);

async function loadData() {
  loading.value = true;
  try {
    const [procRes, projRes, cpRes] = await Promise.all([
      fetchProcurementsApi(),
      fetchProjectsApi({ page: 1, size: 200 }),
      fetchCounterpartiesApi({ page: 1, size: 200 })
    ]);
    list.value = procRes || [];
    projects.value = projRes?.rows || [];
    counterparties.value = cpRes?.rows || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载采购结果列表失败');
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  search.projectId = null;
  search.procMethod = null;
  search.keyword = '';
}

function handleExport() {
  exportRowsToCsv(
    '采购结果登记台账',
    ['采购编号', '项目名称', '采购事项', '采购方式', '成交单位', '成交金额(元)', '成交日期', '依据文号', '状态', '登记人'],
    rows.value.map(r => [
      r.procNo,
      getProjectName(r),
      r.title,
      METHOD_MAP[r.procMethod] || r.procMethod,
      getWinnerName(r),
      r.dealAmount,
      r.dealDate,
      r.docRef || '-',
      STATUS_MAP[r.status]?.label || r.status,
      r.createdBy
    ])
  );
}

/* ===== 新增采购结果 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  projectId: null as number | null,
  title: '',
  procMethod: 'OPEN_TENDER' as 'OPEN_TENDER' | 'COMPETITIVE_NEGOTIATION' | 'FRAMEWORK' | 'DIRECT',
  winnerCounterpartyId: null as number | null,
  dealAmount: 500000,
  dealDate: dayjs().format('YYYY-MM-DD') as string | null,
  docRef: '',
  remark: ''
});

function openCreateModal() {
  createForm.projectId = projects.value[0]?.id ?? null;
  createForm.title = '';
  createForm.procMethod = 'OPEN_TENDER';
  createForm.winnerCounterpartyId = counterparties.value[0]?.id ?? null;
  createForm.dealAmount = 500000;
  createForm.dealDate = dayjs().format('YYYY-MM-DD');
  createForm.docRef = '';
  createForm.remark = '';
  createVisible.value = true;
}

async function handleCreateSubmit() {
  if (!createForm.projectId || !createForm.winnerCounterpartyId || !createForm.title.trim() || !createForm.dealDate) {
    $jpm.$message.warning('请填写完整的项目、采购事项、成交单位和成交日期');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createProcurementApi({
      projectId: createForm.projectId,
      title: createForm.title.trim(),
      procMethod: createForm.procMethod,
      winnerCounterpartyId: createForm.winnerCounterpartyId,
      dealAmount: Number(createForm.dealAmount || 0),
      dealDate: createForm.dealDate,
      docRef: createForm.docRef.trim() || undefined,
      remark: createForm.remark.trim() || undefined
    });
    $jpm.$message.success(`采购结果 ${res.procNo} 登记成功，可在合同管理中直接关联签约`);
    createVisible.value = false;
    await loadData();
  } catch (e: any) {
    $jpm.$message.error(e?.message || '登记采购结果失败');
  } finally {
    createSubmitting.value = false;
  }
}

const columns = useDraggableColumns<ProcurementVO>('project_manage_procurement', [
  { title: '序号', key: 'idx', width: 60, align: 'center', render: (_r, i) => i + 1 },
  { title: '采购编号', key: 'procNo', width: 130, align: 'center' },
  { title: '项目名称', key: 'projectName', minWidth: 165, ellipsis: { tooltip: true }, render: r => getProjectName(r) },
  { title: '采购事项', key: 'title', minWidth: 200, ellipsis: { tooltip: true } },
  {
    title: '采购方式',
    key: 'procMethod',
    width: 105,
    align: 'center',
    render: r => METHOD_MAP[r.procMethod] || r.procMethod
  },
  { title: '成交单位', key: 'winnerName', minWidth: 170, ellipsis: { tooltip: true }, render: r => getWinnerName(r) },
  { title: '成交金额(元)', key: 'dealAmount', width: 130, align: 'right', render: r => formatYuan(r.dealAmount) },
  { title: '成交日期', key: 'dealDate', width: 112, align: 'center' },
  { title: '依据文号', key: 'docRef', width: 145, ellipsis: { tooltip: true }, render: r => r.docRef || '-' },
  { title: '登记人', key: 'createdBy', width: 105, align: 'center', render: r => renderUserAvatarCell(r.createdBy) },
  {
    title: '状态',
    key: 'status',
    width: 108,
    align: 'center',
    render: r => {
      const cfg = STATUS_MAP[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '13px', fontWeight: 500 } }, cfg.label);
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
        <span class="filter-label">所属项目：</span>
        <JpmSelect
          v-model:value="search.projectId"
          :options="projectOptions"
          placeholder="请选择项目"
          filterable
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">采购方式：</span>
        <JpmSelect
          v-model:value="search.procMethod"
          :options="[
            { label: '公开招标', value: 'OPEN_TENDER' },
            { label: '竞争性磋商', value: 'COMPETITIVE_NEGOTIATION' },
            { label: '框架协议', value: 'FRAMEWORK' },
            { label: '直接采购', value: 'DIRECT' }
          ]"
          placeholder="请选择"
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">关键词：</span>
        <JpmInput v-model:value="search.keyword" placeholder="采购编号 / 事项 / 成交单位" clearable />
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
        新增采购结果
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
      :scroll-x="1480"
    />

    <JpmModal v-model:show="createVisible" preset="card" title="新增采购结果登记" class="w-580px">
      <JpmForm label-placement="left" :label-width="96">
        <JpmFormItem label="所属项目">
          <JpmSelect v-model:value="createForm.projectId" :options="projectOptions" filterable placeholder="请选择项目" />
        </JpmFormItem>
        <JpmFormItem label="采购事项">
          <JpmInput v-model:value="createForm.title" placeholder="请输入采购标段或事项名称" />
        </JpmFormItem>
        <JpmFormItem label="采购方式">
          <JpmSelect
            v-model:value="createForm.procMethod"
            :options="[
              { label: '公开招标', value: 'OPEN_TENDER' },
              { label: '竞争性磋商', value: 'COMPETITIVE_NEGOTIATION' },
              { label: '框架协议', value: 'FRAMEWORK' },
              { label: '直接采购', value: 'DIRECT' }
            ]"
          />
        </JpmFormItem>
        <JpmFormItem label="中标/成交单位">
          <JpmSelect
            v-model:value="createForm.winnerCounterpartyId"
            :options="counterpartyOptions"
            filterable
            placeholder="请选择中标单位"
          />
        </JpmFormItem>
        <JpmFormItem label="成交金额(元)">
          <JpmInputNumber v-model:value="createForm.dealAmount" :min="1" :step="50000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="成交日期">
          <JpmDatePicker
            v-model:formatted-value="createForm.dealDate"
            type="date"
            value-format="yyyy-MM-dd"
            class="w-full"
          />
        </JpmFormItem>
        <JpmFormItem label="依据文号">
          <JpmInput v-model:value="createForm.docRef" placeholder="如：中标通知书号 / 招采办〔2026〕12号" />
        </JpmFormItem>
        <JpmFormItem label="备注说明">
          <JpmInput v-model:value="createForm.remark" type="textarea" :rows="2" placeholder="选填" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">保存登记</JpmButton>
        </div>
      </template>
    </JpmModal>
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

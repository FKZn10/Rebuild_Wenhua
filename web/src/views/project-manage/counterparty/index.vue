<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { createCounterpartyApi, fetchCounterpartiesApi, type CounterpartyVO } from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'project-manage_counterparty' });

const fgStore = useFundGuardStore();

const loading = ref(false);
const list = ref<CounterpartyVO[]>([]);

const search = reactive({
  keyword: '',
  partyType: null as string | null
});

const PARTY_TYPE_MAP: Record<string, { label: string; color: string }> = {
  CONTRACTOR: { label: '施工单位', color: '#2b85f5' },
  SUPPLIER: { label: '材料供应', color: '#0f9d58' },
  SUPERVISOR: { label: '监理单位', color: '#7c3aed' },
  DESIGN: { label: '设计单位', color: '#d97706' }
};

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

const rows = computed(() =>
  list.value.filter(item => {
    if (search.partyType && item.partyType !== search.partyType) return false;
    if (search.keyword.trim()) {
      const kw = search.keyword.trim().toLowerCase();
      const matched =
        item.companyName.toLowerCase().includes(kw) ||
        item.creditCode.toLowerCase().includes(kw) ||
        (item.contactName || '').toLowerCase().includes(kw);
      if (!matched) return false;
    }
    return true;
  })
);

async function loadData() {
  loading.value = true;
  try {
    const res = await fetchCounterpartiesApi({ page: 1, size: 200 });
    list.value = res?.rows || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载参建单位失败');
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  search.keyword = '';
  search.partyType = null;
}

function handleExport() {
  exportRowsToCsv(
    '参建单位名录',
    ['参建单位名称', '统一社会信用代码', '单位类别', '开户行', '银行账号', '联系人', '联系电话'],
    rows.value.map(r => [
      r.companyName,
      r.creditCode,
      PARTY_TYPE_MAP[r.partyType]?.label || r.partyType,
      r.bankName || '-',
      r.bankAccount || '-',
      r.contactName || '-',
      r.contactPhone || '-'
    ])
  );
}

/* ===== 新增参建单位 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  companyName: '',
  creditCode: '',
  partyType: 'CONTRACTOR',
  bankName: '',
  bankAccount: '',
  contactName: '',
  contactPhone: ''
});

function openCreateModal() {
  createForm.companyName = '';
  createForm.creditCode = '';
  createForm.partyType = 'CONTRACTOR';
  createForm.bankName = '';
  createForm.bankAccount = '';
  createForm.contactName = '';
  createForm.contactPhone = '';
  createVisible.value = true;
}

async function handleCreateSubmit() {
  if (!createForm.companyName.trim() || !createForm.creditCode.trim()) {
    $jpm.$message.warning('请填写单位名称与统一社会信用代码');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createCounterpartyApi({
      companyName: createForm.companyName.trim(),
      creditCode: createForm.creditCode.trim(),
      partyType: createForm.partyType,
      bankName: createForm.bankName.trim() || undefined,
      bankAccount: createForm.bankAccount.trim() || undefined,
      contactName: createForm.contactName.trim() || undefined,
      contactPhone: createForm.contactPhone.trim() || undefined
    });
    $jpm.$message.success(`参建单位「${res.companyName}」已入库`);
    createVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '新增参建单位失败');
  } finally {
    createSubmitting.value = false;
  }
}

const columns = useDraggableColumns<CounterpartyVO>('project_manage_counterparty', [
  { title: '序号', key: 'idx', width: 60, align: 'center', render: (_r, i) => i + 1 },
  { title: '参建单位名称', key: 'companyName', minWidth: 210, ellipsis: { tooltip: true } },
  { title: '统一社会信用代码', key: 'creditCode', width: 195, align: 'center' },
  {
    title: '单位类别',
    key: 'partyType',
    width: 100,
    align: 'center',
    render: r => {
      const cfg = PARTY_TYPE_MAP[r.partyType] || { label: r.partyType, color: '#666' };
      return h('span', { style: { color: cfg.color, fontWeight: 500, fontSize: '13px' } }, cfg.label);
    }
  },
  { title: '开户行', key: 'bankName', minWidth: 165, ellipsis: { tooltip: true }, render: r => r.bankName || '-' },
  { title: '银行账号', key: 'bankAccount', width: 185, align: 'center', render: r => r.bankAccount || '-' },
  { title: '联系人', key: 'contactName', width: 110, align: 'center', render: r => renderUserAvatarCell(r.contactName) },
  { title: '联系电话', key: 'contactPhone', width: 135, align: 'center', render: r => r.contactPhone || '-' }
]);

onMounted(() => {
  void loadData();
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <div class="filter-row">
      <div class="filter-item">
        <span class="filter-label">单位关键词：</span>
        <JpmInput v-model:value="search.keyword" placeholder="单位名称 / 信用代码 / 联系人" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">单位类别：</span>
        <JpmSelect
          v-model:value="search.partyType"
          :options="[
            { label: '施工单位', value: 'CONTRACTOR' },
            { label: '材料供应', value: 'SUPPLIER' },
            { label: '监理单位', value: 'SUPERVISOR' },
            { label: '设计单位', value: 'DESIGN' }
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
        新增参建单位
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
      :scroll-x="1220"
    />

    <JpmModal v-model:show="createVisible" preset="card" title="新增参建单位" class="w-560px">
      <JpmForm label-placement="left" :label-width="116">
        <JpmFormItem label="单位名称">
          <JpmInput v-model:value="createForm.companyName" placeholder="请输入参建单位全称" />
        </JpmFormItem>
        <JpmFormItem label="统一社会信用代码">
          <JpmInput v-model:value="createForm.creditCode" placeholder="18位统一社会信用代码" />
        </JpmFormItem>
        <JpmFormItem label="单位类别">
          <JpmSelect
            v-model:value="createForm.partyType"
            :options="[
              { label: '施工单位', value: 'CONTRACTOR' },
              { label: '材料供应', value: 'SUPPLIER' },
              { label: '监理单位', value: 'SUPERVISOR' },
              { label: '设计单位', value: 'DESIGN' }
            ]"
          />
        </JpmFormItem>
        <JpmFormItem label="开户银行">
          <JpmInput v-model:value="createForm.bankName" placeholder="请输入对公账户开户行" />
        </JpmFormItem>
        <JpmFormItem label="银行账号">
          <JpmInput v-model:value="createForm.bankAccount" placeholder="请输入对公银行账号" />
        </JpmFormItem>
        <JpmFormItem label="项目联系人">
          <JpmInput v-model:value="createForm.contactName" placeholder="请输入联系人姓名" />
        </JpmFormItem>
        <JpmFormItem label="联系电话">
          <JpmInput v-model:value="createForm.contactPhone" placeholder="请输入手机或办公电话" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">保存</JpmButton>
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

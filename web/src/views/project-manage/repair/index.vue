<script lang="ts" setup>
import { computed, h, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useAuthStore } from '@/store/modules/auth';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import {
  closeRepairApi,
  createRepairApi,
  fetchRepairsApi,
  triageRepairApi,
  type RepairReportVO
} from '@/service/api/campus';
import { fetchContractsApi, type ContractVO } from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'project-manage_repair' });

const authStore = useAuthStore();
const fgStore = useFundGuardStore();

const loading = ref(false);
const list = ref<RepairReportVO[]>([]);
const contracts = ref<ContractVO[]>([]);

const DEFAULT_BUILDINGS = [
  '博学楼',
  '笃志楼',
  '本立楼',
  '道生楼',
  '教学楼一区',
  '教学楼二区',
  '文博楼（图书馆）',
  '工程实训楼',
  '文盛苑学生公寓',
  '文景园食堂',
  '文新园食堂',
  '行政楼',
  '大学生活动中心',
  '室内体育馆',
  '风雨操场'
];

const search = reactive({
  buildingName: null as string | null,
  routeType: null as string | null,
  status: null as string | null
});

const buildingOptions = computed(() => {
  const set = new Set<string>(DEFAULT_BUILDINGS);
  list.value.forEach(item => {
    if (item.buildingName) set.add(item.buildingName);
  });
  return Array.from(set).map(name => ({ label: name, value: name }));
});

const ROUTE_MAP: Record<string, { label: string; color: string }> = {
  PENDING_TRIAGE: { label: '待分流', color: '#d97706' },
  WARRANTY: { label: '保修返修', color: '#2b85f5' },
  MINOR_REPAIR: { label: '零星维修', color: '#7c3aed' },
  FORMAL_PROJECT: { label: '正式立项', color: '#16a34a' }
};

const STATUS_MAP: Record<string, { label: string; color: string }> = {
  OPEN: { label: '待处理', color: '#d97706' },
  IN_PROGRESS: { label: '实施中', color: '#2b85f5' },
  CLOSED: { label: '已销项', color: '#16a34a' }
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
    if (search.buildingName && !item.buildingName.includes(search.buildingName)) return false;
    if (search.routeType && item.routeType !== search.routeType) return false;
    if (search.status && item.status !== search.status) return false;
    return true;
  })
);

async function loadData() {
  loading.value = true;
  try {
    const [repairsRes, contractsRes] = await Promise.all([
      fetchRepairsApi(),
      fetchContractsApi({ page: 1, size: 200 })
    ]);
    list.value = repairsRes || [];
    contracts.value = contractsRes?.rows || [];
  } catch (e: any) {
    $jpm.$message.error(e?.message || '加载修缮申报列表失败');
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  search.buildingName = null;
  search.routeType = null;
  search.status = null;
}

function handleExport() {
  exportRowsToCsv(
    '修缮申报与立项分流台账',
    ['申报编号', '修缮事项', '楼栋', '具体位置', '报修部门', '报修人', '预估金额(元)', '分流路径', '状态', '申报时间'],
    rows.value.map(r => [
      r.reportNo,
      r.title,
      r.buildingName,
      r.locationDetail || '-',
      r.reporterDept,
      r.reporterName,
      r.estimatedAmount,
      ROUTE_MAP[r.routeType]?.label || r.routeType,
      STATUS_MAP[r.status]?.label || r.status,
      r.createdAt
    ])
  );
}

/* ===== 新增修缮申报 ===== */
const createVisible = ref(false);
const createSubmitting = ref(false);
const createForm = reactive({
  title: '',
  buildingName: '博学楼',
  locationDetail: '',
  reporterDept: '后勤保障处',
  reporterName: authStore.userInfo.userName || '基建经办人',
  reporterPhone: '',
  estimatedAmount: 50000,
  description: ''
});

function openCreateModal() {
  createForm.title = '';
  createForm.buildingName = '博学楼';
  createForm.locationDetail = '';
  createForm.reporterDept = '后勤保障处';
  createForm.reporterName = authStore.userInfo.userName || '基建经办人';
  createForm.reporterPhone = '';
  createForm.estimatedAmount = 50000;
  createForm.description = '';
  createVisible.value = true;
}

async function handleCreateSubmit() {
  if (!createForm.title.trim() || !createForm.buildingName.trim() || !createForm.description.trim()) {
    $jpm.$message.warning('请填写修缮事项、楼栋和问题描述');
    return;
  }
  createSubmitting.value = true;
  try {
    const res = await createRepairApi({
      title: createForm.title.trim(),
      buildingName: createForm.buildingName.trim(),
      locationDetail: createForm.locationDetail.trim() || undefined,
      reporterDept: createForm.reporterDept.trim() || '后勤保障处',
      reporterName: createForm.reporterName.trim() || authStore.userInfo.userName || '经办人',
      reporterPhone: createForm.reporterPhone.trim() || undefined,
      estimatedAmount: Number(createForm.estimatedAmount || 0),
      description: createForm.description.trim()
    });
    $jpm.$message.success(`修缮申报 ${res.reportNo} 已登记，待基建处分流处理`);
    createVisible.value = false;
    await loadData();
  } catch (e: any) {
    $jpm.$message.error(e?.message || '提交修缮申报失败');
  } finally {
    createSubmitting.value = false;
  }
}

/* ===== 分流处理弹窗 ===== */
const triageVisible = ref(false);
const triageSubmitting = ref(false);
const activeRepair = ref<RepairReportVO | null>(null);
const triageForm = reactive({
  routeType: 'MINOR_REPAIR' as 'WARRANTY' | 'MINOR_REPAIR' | 'FORMAL_PROJECT',
  triageRemark: '',
  linkedContractId: null as number | null,
  projectName: '',
  budgetAmount: 0,
  fundCode: '',
  fundName: '',
  fundSource: 'FISCAL',
  managerName: authStore.userInfo.userName || '基建经办人'
});

const contractOptions = computed(() =>
  contracts.value.map(c => ({ label: `${c.contractNo} · ${c.contractName}`, value: c.id }))
);

function openTriageModal(row: RepairReportVO) {
  activeRepair.value = row;
  triageForm.routeType = row.estimatedAmount >= 100000 ? 'FORMAL_PROJECT' : 'MINOR_REPAIR';
  triageForm.triageRemark = '';
  triageForm.linkedContractId = null;
  triageForm.projectName = `${row.buildingName}${row.title}`;
  triageForm.budgetAmount = Number(row.estimatedAmount || 0);
  triageForm.fundCode = `JF-${new Date().getFullYear()}-${String(row.id).padStart(3, '0')}`;
  triageForm.fundName = `${row.buildingName}修缮专项经费`;
  triageForm.fundSource = 'FISCAL';
  triageForm.managerName = authStore.userInfo.userName || '基建经办人';
  triageVisible.value = true;
}

async function handleTriageSubmit() {
  if (!activeRepair.value) return;
  if (triageForm.routeType === 'FORMAL_PROJECT') {
    if (!triageForm.projectName.trim() || Number(triageForm.budgetAmount || 0) <= 0) {
      $jpm.$message.warning('正式立项请填写项目名称和总概算金额');
      return;
    }
  }
  triageSubmitting.value = true;
  try {
    await triageRepairApi(activeRepair.value.id, {
      routeType: triageForm.routeType,
      triageRemark: triageForm.triageRemark.trim() || undefined,
      linkedContractId: triageForm.routeType === 'WARRANTY' ? triageForm.linkedContractId : null,
      projectName: triageForm.routeType === 'FORMAL_PROJECT' ? triageForm.projectName.trim() : undefined,
      budgetAmount: triageForm.routeType === 'FORMAL_PROJECT' ? Number(triageForm.budgetAmount) : undefined,
      fundCode: triageForm.routeType === 'FORMAL_PROJECT' ? triageForm.fundCode.trim() || undefined : undefined,
      fundName: triageForm.routeType === 'FORMAL_PROJECT' ? triageForm.fundName.trim() || undefined : undefined,
      fundSource: triageForm.routeType === 'FORMAL_PROJECT' ? triageForm.fundSource : undefined,
      managerName: triageForm.routeType === 'FORMAL_PROJECT' ? triageForm.managerName.trim() || undefined : undefined
    });
    const msg =
      triageForm.routeType === 'FORMAL_PROJECT'
        ? '已完成分流并自动立项入总盘，可在经费台账与项目看板查看'
        : '分流处理成功';
    $jpm.$message.success(msg);
    triageVisible.value = false;
    await Promise.all([loadData(), fgStore.syncFromBackend()]);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '分流处理失败');
  } finally {
    triageSubmitting.value = false;
  }
}

/* ===== 销项确认弹窗 ===== */
const closeVisible = ref(false);
const closeSubmitting = ref(false);
const closeTarget = ref<RepairReportVO | null>(null);
const closeRemark = ref('');

function openCloseModal(row: RepairReportVO) {
  closeTarget.value = row;
  closeRemark.value = row.routeType === 'FORMAL_PROJECT' ? '竣工联合验收合格，隐患已消除，确认销项' : '';
  closeVisible.value = true;
}

async function handleCloseSubmit() {
  if (!closeTarget.value) return;
  if (closeTarget.value.routeType !== 'FORMAL_PROJECT' && !closeRemark.value.trim()) {
    $jpm.$message.warning('保修返修或零星维修销项须填写完工复验确认说明');
    return;
  }
  closeSubmitting.value = true;
  try {
    await closeRepairApi(closeTarget.value.id, { closeRemark: closeRemark.value.trim() || undefined });
    $jpm.$message.success(`修缮单 ${closeTarget.value.reportNo} 已确认销项`);
    closeVisible.value = false;
    await loadData();
  } catch (e: any) {
    $jpm.$message.error(e?.message || '销项操作失败');
  } finally {
    closeSubmitting.value = false;
  }
}

/* ===== 详情抽屉 ===== */
const detailVisible = ref(false);
const detailRow = ref<RepairReportVO | null>(null);

function openDetail(row: RepairReportVO) {
  detailRow.value = row;
  detailVisible.value = true;
}

const columns = useDraggableColumns<RepairReportVO>('project_manage_repair', [
  { title: '序号', key: 'idx', width: 60, align: 'center', render: (_r, i) => i + 1 },
  { title: '申报编号', key: 'reportNo', width: 128, align: 'center' },
  { title: '修缮事项', key: 'title', minWidth: 190, ellipsis: { tooltip: true } },
  { title: '楼栋', key: 'buildingName', width: 145, ellipsis: { tooltip: true } },
  { title: '具体位置', key: 'locationDetail', width: 130, ellipsis: { tooltip: true }, render: r => r.locationDetail || '-' },
  { title: '报修部门', key: 'reporterDept', width: 115, ellipsis: { tooltip: true } },
  { title: '报修人', key: 'reporterName', width: 110, align: 'center', render: r => renderUserAvatarCell(r.reporterName) },
  { title: '预估金额(元)', key: 'estimatedAmount', width: 125, align: 'right', render: r => formatYuan(r.estimatedAmount) },
  {
    title: '分流路径',
    key: 'routeType',
    width: 96,
    align: 'center',
    render: r => {
      const cfg = ROUTE_MAP[r.routeType] || { label: r.routeType, color: '#666' };
      return h('span', { style: { color: cfg.color, fontWeight: 500, fontSize: '13px' } }, cfg.label);
    }
  },
  {
    title: '状态',
    key: 'status',
    width: 82,
    align: 'center',
    render: r => {
      const cfg = STATUS_MAP[r.status] || { label: r.status, color: '#666' };
      return h('span', { style: { color: cfg.color, fontSize: '13px' } }, cfg.label);
    }
  },
  { title: '申报时间', key: 'createdAt', width: 155, align: 'center', render: r => (r.createdAt || '').slice(0, 16) },
  {
    title: '操作',
    key: 'actions',
    width: 155,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openDetail(row) }, '详情')
      ];
      if (row.routeType === 'PENDING_TRIAGE' && row.status === 'OPEN') {
        links.push(
          h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openTriageModal(row) }, '分流处理')
        );
      } else if (row.status === 'IN_PROGRESS') {
        links.push(
          h('a', { class: 'text-#16a34a cursor-pointer hover:underline', onClick: () => openCloseModal(row) }, '确认销项')
        );
      }
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, links);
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
        <span class="filter-label">所在楼栋：</span>
        <JpmSelect
          v-model:value="search.buildingName"
          :options="buildingOptions"
          placeholder="选择或输入楼栋"
          filterable
          tag
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">分流路径：</span>
        <JpmSelect
          v-model:value="search.routeType"
          :options="[
            { label: '待分流', value: 'PENDING_TRIAGE' },
            { label: '保修返修', value: 'WARRANTY' },
            { label: '零星维修', value: 'MINOR_REPAIR' },
            { label: '正式立项', value: 'FORMAL_PROJECT' }
          ]"
          placeholder="请选择"
          clearable
          class="flex-1"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">单据状态：</span>
        <JpmSelect
          v-model:value="search.status"
          :options="[
            { label: '待处理', value: 'OPEN' },
            { label: '实施中', value: 'IN_PROGRESS' },
            { label: '已销项', value: 'CLOSED' }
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
        新增修缮申报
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
      :scroll-x="1520"
    />

    <!-- 新增修缮申报弹窗 -->
    <JpmModal v-model:show="createVisible" preset="card" title="新增修缮申报" class="w-580px">
      <JpmForm label-placement="left" :label-width="96">
        <JpmFormItem label="修缮事项">
          <JpmInput v-model:value="createForm.title" placeholder="例如：屋面防水卷材局部渗漏修缮" />
        </JpmFormItem>
        <JpmFormItem label="所在楼栋">
          <JpmSelect
            v-model:value="createForm.buildingName"
            :options="buildingOptions"
            filterable
            tag
            placeholder="请选择或输入楼栋名称"
          />
        </JpmFormItem>
        <JpmFormItem label="具体位置">
          <JpmInput v-model:value="createForm.locationDetail" placeholder="例如：三楼东侧阅览室吊顶" />
        </JpmFormItem>
        <JpmFormItem label="报修部门">
          <JpmInput v-model:value="createForm.reporterDept" placeholder="请输入使用单位或报修部门" />
        </JpmFormItem>
        <JpmFormItem label="报修人">
          <JpmInput v-model:value="createForm.reporterName" placeholder="请输入联系人姓名" />
        </JpmFormItem>
        <JpmFormItem label="联系电话">
          <JpmInput v-model:value="createForm.reporterPhone" placeholder="请输入联系电话（选填）" />
        </JpmFormItem>
        <JpmFormItem label="预估金额(元)">
          <JpmInputNumber v-model:value="createForm.estimatedAmount" :min="0" :step="10000" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="修缮说明">
          <JpmInput
            v-model:value="createForm.description"
            type="textarea"
            :rows="3"
            placeholder="请详细说明隐患或损坏情况及修缮诉求"
          />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="createVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="createSubmitting" @click="handleCreateSubmit">提交申报</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 分流处理弹窗 -->
    <JpmModal v-model:show="triageVisible" preset="card" title="修缮分流处理" class="w-600px">
      <div v-if="activeRepair" class="mb-14px rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
        <div>
          <span class="font-600 text-#1f2937">{{ activeRepair.reportNo }} · {{ activeRepair.title }}</span>
        </div>
        <div class="mt-4px">
          楼栋：{{ activeRepair.buildingName }}（{{ activeRepair.locationDetail || '未填具体位置' }}） ｜ 预估金额：¥{{ formatYuan(activeRepair.estimatedAmount) }}
        </div>
      </div>

      <JpmForm label-placement="left" :label-width="102">
        <JpmFormItem label="分流去向">
          <JpmRadioGroup v-model:value="triageForm.routeType">
            <JpmSpace>
              <JpmRadio value="WARRANTY">保修返修</JpmRadio>
              <JpmRadio value="MINOR_REPAIR">零星维修</JpmRadio>
              <JpmRadio value="FORMAL_PROJECT">正式立项</JpmRadio>
            </JpmSpace>
          </JpmRadioGroup>
        </JpmFormItem>

        <JpmFormItem v-if="triageForm.routeType === 'WARRANTY'" label="关联原合同">
          <JpmSelect
            v-model:value="triageForm.linkedContractId"
            :options="contractOptions"
            filterable
            clearable
            placeholder="选择质保期内的原施工合同"
          />
        </JpmFormItem>

        <template v-if="triageForm.routeType === 'FORMAL_PROJECT'">
          <JpmAlert type="info" :bordered="false" class="mb-12px">
            选择「正式立项」提交后，系统将自动在项目总盘生成正式基建修缮项目，并纳入经费台账统筹管理。
          </JpmAlert>
          <JpmFormItem label="立项项目名称">
            <JpmInput v-model:value="triageForm.projectName" placeholder="请输入正式立项名称" />
          </JpmFormItem>
          <JpmFormItem label="批复总概算(元)">
            <JpmInputNumber v-model:value="triageForm.budgetAmount" :min="1" :step="50000" class="w-full" />
          </JpmFormItem>
          <JpmFormItem label="经费编号">
            <JpmInput v-model:value="triageForm.fundCode" placeholder="例如：JF-2026-008" />
          </JpmFormItem>
          <JpmFormItem label="经费名称">
            <JpmInput v-model:value="triageForm.fundName" placeholder="例如：教学楼维修改造专项" />
          </JpmFormItem>
          <JpmFormItem label="资金来源">
            <JpmSelect
              v-model:value="triageForm.fundSource"
              :options="[
                { label: '财政拨款', value: 'FISCAL' },
                { label: '学校自筹', value: 'SELF_FUNDED' }
              ]"
            />
          </JpmFormItem>
          <JpmFormItem label="项目负责人">
            <JpmInput v-model:value="triageForm.managerName" placeholder="请输入项目负责人姓名" />
          </JpmFormItem>
        </template>

        <JpmFormItem :label="triageForm.routeType === 'MINOR_REPAIR' ? '派单说明' : '分流意见'">
          <JpmInput
            v-model:value="triageForm.triageRemark"
            type="textarea"
            :rows="3"
            :placeholder="triageForm.routeType === 'MINOR_REPAIR' ? '填写零星维修派单班组、要求及完成时限' : '填写分流处理说明'"
          />
        </JpmFormItem>
      </JpmForm>

      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="triageVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="triageSubmitting" @click="handleTriageSubmit">确认分流</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 详情抽屉 -->
    <JpmDrawer v-model:show="detailVisible" :width="560">
      <JpmDrawerContent :title="`修缮申报详情 - ${detailRow?.reportNo || ''}`" closable>
        <div v-if="detailRow" class="flex flex-col gap-14px">
          <JpmDescriptions :column="2" bordered size="small">
            <JpmDescriptionsItem label="申报编号">{{ detailRow.reportNo }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="单据状态">{{ STATUS_MAP[detailRow.status]?.label || detailRow.status }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="修缮事项" :span="2">{{ detailRow.title }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="所在楼栋">{{ detailRow.buildingName }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="具体位置">{{ detailRow.locationDetail || '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="报修部门">{{ detailRow.reporterDept }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="报修人">{{ detailRow.reporterName }} {{ detailRow.reporterPhone ? `(${detailRow.reporterPhone})` : '' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="预估金额">¥{{ formatYuan(detailRow.estimatedAmount) }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="分流路径">{{ ROUTE_MAP[detailRow.routeType]?.label || detailRow.routeType }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="关联原合同">{{ detailRow.linkedContractId ? `合同 #${detailRow.linkedContractId}` : '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="关联正式项目">{{ detailRow.linkedProjectId ? `项目 #${detailRow.linkedProjectId}` : '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="申报时间">{{ detailRow.createdAt }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="销项时间">{{ detailRow.closedAt || '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="问题描述" :span="2">{{ detailRow.description }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="分流/派单意见" :span="2">{{ detailRow.triageRemark || '-' }}</JpmDescriptionsItem>
            <JpmDescriptionsItem label="销项复验说明" :span="2">{{ detailRow.closeRemark || '-' }}</JpmDescriptionsItem>
          </JpmDescriptions>
        </div>
      </JpmDrawerContent>
    </JpmDrawer>

    <!-- 销项确认弹窗 -->
    <JpmModal v-model:show="closeVisible" preset="card" title="修缮隐患销项确认" class="w-540px">
      <div v-if="closeTarget" class="flex flex-col gap-12px">
        <div class="rounded-4px bg-#f8f9fb p-10px text-12.5px text-#4b5563">
          <div class="font-600 text-#1f2937">{{ closeTarget.reportNo }} · {{ closeTarget.title }}</div>
          <div class="mt-4px">楼栋：{{ closeTarget.buildingName }} ｜ 分流路径：{{ ROUTE_MAP[closeTarget.routeType]?.label || closeTarget.routeType }}</div>
        </div>
        <JpmAlert v-if="closeTarget.routeType === 'FORMAL_PROJECT'" type="info" :bordered="false">
          正式立项修缮工程须在「施工过程管理 → 竣工联合验收」完成三方验收且结论为「合格（PASS）」后才可销项。
        </JpmAlert>
        <JpmAlert v-else type="warning" :bordered="false">
          保修返修或零星维修销项须如实填写完工与复验确认说明，留痕备查。
        </JpmAlert>
        <JpmForm label-placement="left" :label-width="96">
          <JpmFormItem label="销项复验说明">
            <JpmInput
              v-model:value="closeRemark"
              type="textarea"
              :rows="3"
              placeholder="请填写现场完工复验结果、使用单位确认情况等"
            />
          </JpmFormItem>
        </JpmForm>
      </div>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="closeVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="closeSubmitting" @click="handleCloseSubmit">确认销项</JpmButton>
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

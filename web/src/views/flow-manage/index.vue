<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import {
  fetchWfDefinitionsApi,
  fetchWfInstanceDetailApi,
  fetchWfInstancesApi,
  pushWfAuditApi,
  reassignWfTaskApi,
  updateWfNodeApi,
  voidWfInstanceApi,
  type WfDefinitionVO,
  type WfInstanceDetailVO,
  type WfInstanceVO,
  type WfNodeVO
} from '@/service/api/campus';
import {
  dispatchOutboxApi,
  fetchInfraStatusApi,
  fetchOutboxEventsApi,
  type InfraStatusVO,
  type OutboxEventVO
} from '@/service/api/fundGuard';
import WorkflowProgressBar from '@/components/campus/WorkflowProgressBar.vue';
import CountersignPrintModal from '@/components/campus/CountersignPrintModal.vue';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { DEMO_ROLES, useAuthStore } from '@/store/modules/auth';
import { $jpm } from '@/components/jpmUi';
import { formatDateTime, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'flow-manage' });

const authStore = useAuthStore();
const activeTab = ref('templates');

const isAdmin = computed(() => authStore.activeRoleCode === 'ADMIN');

const ROLE_LABELS: Record<string, string> = {
  ADMIN: '基建与后勤处',
  OPERATOR: '经办人（基建科）',
  AUDIT: '审计法务处',
  FINANCE: '计划财务处',
  LEADER: '分管校领导'
};

const ROLE_OPTIONS = DEMO_ROLES.map(r => ({ label: r.label, value: r.code }));

const BIZ_TYPE_LABELS: Record<string, string> = {
  CONTRACT_SIGN: '合同会签',
  CONTRACT_CHANGE: '变更签证',
  PAYMENT_APPLY: '工程款支付',
  SITE_ENTRY: '施工入校审批',
  SITE_PERMIT: '开工与作业许可',
  COMPLETION_ACCEPTANCE: '竣工联合验收',
  SETTLEMENT_APPROVAL: '竣工结算审定'
};

const BIZ_TYPE_OPTIONS = Object.entries(BIZ_TYPE_LABELS).map(([value, label]) => ({ value, label }));

const MODE_LABELS: Record<string, string> = {
  SERIAL: '串行审批',
  PARALLEL_ALL: '并行会签（全员通过）',
  OR_ANY: '或签（任一通过）'
};

const MODE_OPTIONS = [
  { label: '串行审批', value: 'SERIAL' },
  { label: '并行会签（全员通过）', value: 'PARALLEL_ALL' },
  { label: '或签（任一通过）', value: 'OR_ANY' }
];

const EDITABLE_FIELD_OPTIONS = [
  { label: '是否需要审计确认', value: 'needAuditConfirm' },
  { label: '投控测算金额', value: 'assessedAmount' },
  { label: '核定金额', value: 'approvedAmount' },
  { label: '核减理由', value: 'deductReason' },
  { label: '资金来源', value: 'fundSource' },
  { label: '初审造价', value: 'prelimAmount' },
  { label: '审计意见', value: 'auditFeedback' },
  { label: '质保金比例', value: 'retentionRate' },
  { label: '质保金到期日', value: 'retentionDueDate' },
  { label: '验收结论', value: 'conclusion' },
  { label: '整改项清单', value: 'rectifications' }
];

const INSTANCE_STATUS_MAP: Record<string, { label: string; color: string }> = {
  RUNNING: { label: '会签审批中', color: '#2b85f5' },
  APPROVED: { label: '已审定通过', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  RETURNED: { label: '已退回', color: '#d97706' },
  WITHDRAWN: { label: '已撤回', color: '#6b7280' },
  VOIDED: { label: '已作废', color: '#909399' }
};

const INSTANCE_STATUS_OPTIONS = Object.entries(INSTANCE_STATUS_MAP).map(([value, item]) => ({
  value,
  label: item.label
}));

const AUDIT_PUSH_LABELS: Record<string, { label: string; color: string }> = {
  NOT_REQUIRED: { label: '无需推送', color: '#909399' },
  NONE: { label: '无需推送', color: '#909399' },
  PENDING: { label: '待推送', color: '#d97706' },
  SENT: { label: '已推送审计', color: '#16a34a' },
  PUSHED: { label: '已推送审计', color: '#16a34a' },
  FAILED: { label: '推送失败', color: '#dc2626' }
};

function formatRoles(raw: string) {
  return (raw || '')
    .split(',')
    .map(r => r.trim())
    .filter(Boolean)
    .map(r => ROLE_LABELS[r] || r)
    .join('、');
}

function formatAmountRange(minVal: number | null, maxVal: number | null) {
  if (minVal === null && maxVal === null) return '不限金额';
  if (minVal !== null && maxVal !== null) return `¥${formatYuan(minVal)} ~ ¥${formatYuan(maxVal)}`;
  if (minVal !== null) return `≥ ¥${formatYuan(minVal)}`;
  return `≤ ¥${formatYuan(maxVal)}`;
}

/* ==================== Tab 1: 审批模板与节点权限 ==================== */
const definitions = ref<WfDefinitionVO[]>([]);
const defLoading = ref(false);
const selectedDefId = ref<number | null>(null);

const selectedDef = computed(() => definitions.value.find(d => d.id === selectedDefId.value) || definitions.value[0] || null);
const selectedNodes = computed(() =>
  selectedDef.value ? [...(selectedDef.value.nodes || [])].sort((a, b) => a.stepOrder - b.stepOrder) : []
);

async function loadDefinitions() {
  defLoading.value = true;
  try {
    const res = await fetchWfDefinitionsApi();
    definitions.value = res || [];
    if (!selectedDefId.value && definitions.value.length > 0) {
      selectedDefId.value = definitions.value[0].id;
    }
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载审批模板失败');
  } finally {
    defLoading.value = false;
  }
}

const editNodeVisible = ref(false);
const editNodeSubmitting = ref(false);
const editingNode = ref<WfNodeVO | null>(null);
const editNodeForm = reactive({
  approvalMode: 'SERIAL' as 'SERIAL' | 'PARALLEL_ALL' | 'OR_ANY',
  assigneeRoles: [] as string[],
  minAmount: null as number | null,
  maxAmount: null as number | null,
  editableFields: [] as string[]
});

function openEditNode(node: WfNodeVO) {
  editingNode.value = node;
  editNodeForm.approvalMode = node.approvalMode;
  editNodeForm.assigneeRoles = (node.assigneeRoles || '')
    .split(',')
    .map(s => s.trim())
    .filter(Boolean);
  editNodeForm.minAmount = node.minAmount;
  editNodeForm.maxAmount = node.maxAmount;
  editNodeForm.editableFields = (node.editableFields || '')
    .split(/[,，]/)
    .map(s => s.trim())
    .filter(Boolean);
  editNodeVisible.value = true;
}

async function handleSaveNode() {
  if (!editingNode.value) return;
  if (editNodeForm.assigneeRoles.length === 0) {
    $jpm.$message.warning('请至少选择一个办理处室');
    return;
  }
  editNodeSubmitting.value = true;
  try {
    await updateWfNodeApi(editingNode.value.id, {
      approvalMode: editNodeForm.approvalMode,
      assigneeRoles: editNodeForm.assigneeRoles.join(','),
      minAmount: editNodeForm.minAmount,
      maxAmount: editNodeForm.maxAmount,
      editableFields: editNodeForm.editableFields.length > 0 ? editNodeForm.editableFields.join(',') : null
    });
    $jpm.$message.success('节点权限配置已更新');
    editNodeVisible.value = false;
    await loadDefinitions();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '更新节点配置失败');
  } finally {
    editNodeSubmitting.value = false;
  }
}

const nodeColumns = useDraggableColumns<WfNodeVO>('flow_manage_nodes', [
  { title: '步骤', key: 'stepOrder', width: 70, align: 'center', render: r => `第${r.stepOrder}步` },
  { title: '节点名称', key: 'nodeName', minWidth: 150, ellipsis: { tooltip: true } },
  { title: '审批方式', key: 'approvalMode', width: 150, align: 'center', render: r => MODE_LABELS[r.approvalMode] || r.approvalMode },
  { title: '办理处室', key: 'assigneeRoles', minWidth: 200, ellipsis: { tooltip: true }, render: r => formatRoles(r.assigneeRoles) },
  { title: '金额触发区间', key: 'minAmount', width: 175, align: 'center', render: r => formatAmountRange(r.minAmount, r.maxAmount) },
  {
    title: '本节点可填字段',
    key: 'editableFields',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: r => r.editableFields?.split(',').map(key => EDITABLE_FIELD_OPTIONS.find(o => o.value === key)?.label || key).join('、') || '仅填写审批意见'
  },
  {
    title: '允许沟通/退回',
    key: 'allowCoordination',
    width: 115,
    align: 'center',
    render: r => `${r.allowCoordination ? '可沟通' : '禁沟通'} / ${r.allowReturn ? '可退回' : '禁退回'}`
  },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    align: 'center',
    fixed: 'right',
    render(row) {
      if (!isAdmin.value) {
        return h('span', { class: 'text-12px text-#9ca3af' }, '仅管理员可配');
      }
      return h(
        'a',
        {
          class: 'text-#2b85f5 text-13px cursor-pointer hover:underline',
          onClick: () => openEditNode(row)
        },
        '编辑节点'
      );
    }
  }
]);

/* ==================== Tab 2: 流程监控 ==================== */
const monitorLoading = ref(false);
const instances = ref<WfInstanceVO[]>([]);
const monitorSearch = reactive({
  bizType: null as string | null,
  status: null as string | null,
  keyword: ''
});

const monitorPagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

async function loadInstances() {
  monitorLoading.value = true;
  try {
    const params: Record<string, any> = { page: 1, size: 100 };
    if (monitorSearch.bizType) params.bizType = monitorSearch.bizType;
    if (monitorSearch.status) params.status = monitorSearch.status;
    if (monitorSearch.keyword.trim()) params.keyword = monitorSearch.keyword.trim();
    const res = await fetchWfInstancesApi(params);
    instances.value = res?.rows || [];
  } catch (err: any) {
    $jpm.$message.error(err?.message || '查询流程实例失败');
  } finally {
    monitorLoading.value = false;
  }
}

function resetMonitorSearch() {
  monitorSearch.bizType = null;
  monitorSearch.status = null;
  monitorSearch.keyword = '';
  void loadInstances();
}

const filteredInstances = computed(() => {
  const kw = monitorSearch.keyword.trim().toLowerCase();
  return instances.value.filter(item => {
    if (monitorSearch.bizType && item.bizType !== monitorSearch.bizType) return false;
    if (monitorSearch.status && item.status !== monitorSearch.status) return false;
    if (
      kw &&
      !item.instanceNo.toLowerCase().includes(kw) &&
      !item.bizNo.toLowerCase().includes(kw) &&
      !item.title.toLowerCase().includes(kw) &&
      !item.initiatorName.toLowerCase().includes(kw)
    ) {
      return false;
    }
    return true;
  });
});

/* 详情抽屉 & 打印弹窗 */
const detailDrawerVisible = ref(false);
const printModalVisible = ref(false);
const activeDetail = ref<WfInstanceDetailVO | null>(null);
const detailLoading = ref(false);

async function openInstanceDetail(row: WfInstanceVO) {
  detailDrawerVisible.value = true;
  detailLoading.value = true;
  activeDetail.value = null;
  try {
    activeDetail.value = await fetchWfInstanceDetailApi(row.id);
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取流程详情失败');
  } finally {
    detailLoading.value = false;
  }
}

async function openInstancePrint(row: WfInstanceVO) {
  detailLoading.value = true;
  try {
    activeDetail.value = await fetchWfInstanceDetailApi(row.id);
    printModalVisible.value = true;
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取会签单数据失败');
  } finally {
    detailLoading.value = false;
  }
}

/* 更换办理人弹窗 */
const reassignVisible = ref(false);
const reassignSubmitting = ref(false);
const reassignInstance = ref<WfInstanceVO | null>(null);
const reassignTaskOptions = ref<{ label: string; value: number }[]>([]);
const reassignForm = reactive({
  taskId: null as number | null,
  targetRole: null as string | null,
  comment: ''
});

async function openReassignModal(row: WfInstanceVO) {
  reassignInstance.value = row;
  reassignForm.taskId = null;
  reassignForm.targetRole = null;
  reassignForm.comment = '';
  reassignTaskOptions.value = [];
  try {
    const detail = await fetchWfInstanceDetailApi(row.id);
    const activeTasks = (detail.tasks || []).filter(t => t.status === 'PENDING' || t.status === 'COMMUNICATING');
    reassignTaskOptions.value = activeTasks.map(t => ({
      label: `第${t.stepOrder}步 · ${t.nodeName}（当前：${ROLE_LABELS[t.assigneeRole] || t.assigneeRole}）`,
      value: t.id
    }));
    if (reassignTaskOptions.value.length > 0) {
      reassignForm.taskId = reassignTaskOptions.value[0].value;
    }
    reassignVisible.value = true;
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取在办任务失败');
  }
}

async function handleReassignSubmit() {
  if (!reassignInstance.value || !reassignForm.taskId || !reassignForm.targetRole) {
    $jpm.$message.warning('请选择在办任务与目标办理处室');
    return;
  }
  reassignSubmitting.value = true;
  try {
    await reassignWfTaskApi(reassignInstance.value.id, {
      taskId: reassignForm.taskId,
      targetRole: reassignForm.targetRole,
      comment: reassignForm.comment.trim() || '管理员调整办理处室'
    });
    $jpm.$message.success('已更换办理处室');
    reassignVisible.value = false;
    await loadInstances();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '更换办理人失败');
  } finally {
    reassignSubmitting.value = false;
  }
}

/* 强制作废弹窗 */
const voidVisible = ref(false);
const voidSubmitting = ref(false);
const voidInstance = ref<WfInstanceVO | null>(null);
const voidComment = ref('');

function openVoidModal(row: WfInstanceVO) {
  voidInstance.value = row;
  voidComment.value = '';
  voidVisible.value = true;
}

async function handleVoidSubmit() {
  if (!voidInstance.value) return;
  if (!voidComment.value.trim()) {
    $jpm.$message.warning('请填写强制作废原因');
    return;
  }
  voidSubmitting.value = true;
  try {
    await voidWfInstanceApi(voidInstance.value.id, { comment: voidComment.value.trim() });
    $jpm.$message.success('已强制作废该流程');
    voidVisible.value = false;
    await loadInstances();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '作废失败');
  } finally {
    voidSubmitting.value = false;
  }
}

/* 推送审计 */
async function handlePushAudit(row: WfInstanceVO) {
  try {
    await pushWfAuditApi(row.id);
    $jpm.$message.success(`流程 ${row.instanceNo} 已加入审计推送队列`);
    await Promise.all([loadInstances(), loadOutbox()]);
  } catch (err: any) {
    $jpm.$message.error(err?.message || '推送审计失败');
  }
}

const monitorColumns = useDraggableColumns<WfInstanceVO>('flow_manage_instances', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '流程编号', key: 'instanceNo', width: 150, align: 'center' },
  { title: '业务类别', key: 'bizType', width: 118, align: 'center', render: r => BIZ_TYPE_LABELS[r.bizType] || r.bizType },
  { title: '关联单号', key: 'bizNo', width: 132, align: 'center' },
  { title: '事项标题', key: 'title', minWidth: 210, ellipsis: { tooltip: true } },
  {
    title: '涉及金额(元)',
    key: 'amount',
    width: 125,
    align: 'right',
    render: r => (r.amount && r.amount > 0 ? formatYuan(r.amount) : '-')
  },
  { title: '当前环节', key: 'currentNodeName', width: 130, ellipsis: { tooltip: true }, render: r => r.currentNodeName || '-' },
  { title: '发起人', key: 'initiatorName', width: 110, align: 'center', render: r => renderUserAvatarCell(r.initiatorName) },
  {
    title: '流程状态',
    key: 'status',
    width: 100,
    align: 'center',
    render: r => {
      const st = INSTANCE_STATUS_MAP[r.status] || { label: r.status, color: '#606266' };
      return h('span', { style: { color: st.color, fontSize: '13px', fontWeight: 500 } }, st.label);
    }
  },
  {
    title: '审计推送',
    key: 'auditPushStatus',
    width: 96,
    align: 'center',
    render: r => {
      const st = AUDIT_PUSH_LABELS[r.auditPushStatus || 'NONE'] || { label: r.auditPushStatus || '-', color: '#606266' };
      return h('span', { style: { color: st.color, fontSize: '12.5px' } }, st.label);
    }
  },
  { title: '发起时间', key: 'createdAt', width: 152, align: 'center', render: r => formatDateTime(r.createdAt) },
  {
    title: '操作',
    key: 'actions',
    width: 240,
    align: 'center',
    fixed: 'right',
    render(row) {
      const links = [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openInstanceDetail(row) }, '详情'),
        h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openInstancePrint(row) }, '会签单')
      ];
      if (isAdmin.value && row.status === 'RUNNING') {
        links.push(
          h('a', { class: 'text-#d97706 cursor-pointer hover:underline', onClick: () => openReassignModal(row) }, '换办理人'),
          h('a', { class: 'text-#dc2626 cursor-pointer hover:underline', onClick: () => openVoidModal(row) }, '作废')
        );
      }
      if (['ADMIN', 'AUDIT', 'OPERATOR'].includes(authStore.activeRoleCode) && row.status === 'APPROVED' && row.auditPushStatus !== 'SENT' && row.auditPushStatus !== 'PUSHED') {
        links.push(
          h('a', { class: 'text-#16a34a cursor-pointer hover:underline', onClick: () => handlePushAudit(row) }, '推审计')
        );
      }
      return h('div', { class: 'flex items-center justify-center flex-wrap gap-10px text-13px' }, links);
    }
  }
]);

/* ==================== Tab 3: 审计推送记录（Outbox） ==================== */
const outboxLoading = ref(false);
const dispatching = ref(false);
const outboxEvents = ref<OutboxEventVO[]>([]);
const infraStatus = ref<InfraStatusVO>({
  redisEnabled: false,
  redisMode: '本地内存',
  mqEnabled: false,
  mqMode: '本地投递通道',
  pendingOutboxCount: 0,
  sentOutboxCount: 0,
  deadOutboxCount: 0
});

const outboxPagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

async function loadOutbox() {
  outboxLoading.value = true;
  try {
    const [eventsRes, statusRes] = await Promise.allSettled([
      fetchOutboxEventsApi({ page: 1, size: 100, eventType: 'AUDIT_PUSH' }),
      fetchInfraStatusApi()
    ]);
    if (eventsRes.status === 'rejected') throw eventsRes.reason;
    if (statusRes.status === 'rejected') throw statusRes.reason;
    outboxEvents.value = eventsRes.value?.rows || [];
    if (statusRes.status === 'fulfilled' && statusRes.value) infraStatus.value = statusRes.value;
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载审计推送记录失败');
  } finally {
    outboxLoading.value = false;
  }
}

async function handleDispatchOutbox() {
  dispatching.value = true;
  try {
    const res = await dispatchOutboxApi();
    $jpm.$message.success(`补发完成：扫描 ${res.scanned} 条，成功发送 ${res.sent} 条，重试 ${res.retried} 条`);
    await loadOutbox();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '补发推送失败');
  } finally {
    dispatching.value = false;
  }
}

const OUTBOX_STATUS_MAP: Record<string, { label: string; color: string }> = {
  PENDING: { label: '待发送', color: '#d97706' },
  SENT: { label: '已发送', color: '#16a34a' },
  RETRY: { label: '待重试', color: '#2b85f5' },
  DEAD: { label: '发送失败', color: '#dc2626' },
  FAILED: { label: '发送失败', color: '#dc2626' }
};

const outboxColumns = useDraggableColumns<OutboxEventVO>('flow_manage_outbox', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '事件编号', key: 'eventId', width: 165, ellipsis: { tooltip: true } },
  {
    title: '业务对象', key: 'aggregateType', width: 130, align: 'center',
    render: r => BIZ_TYPE_LABELS[r.aggregateType] || (r.aggregateType === 'PROJECT_SETTLEMENT' ? '工程结算' : r.aggregateType)
  },
  { title: '关联单号/ID', key: 'aggregateId', width: 120, align: 'center' },
  { title: '推送事件类型', key: 'eventType', minWidth: 165, render: () => '审计推送（模拟）' },
  {
    title: '推送状态',
    key: 'status',
    width: 95,
    align: 'center',
    render: r => {
      const st = OUTBOX_STATUS_MAP[r.status] || { label: r.status, color: '#606266' };
      return h('span', { style: { color: st.color, fontSize: '13px', fontWeight: 500 } }, st.label);
    }
  },
  { title: '重试次数', key: 'retryCount', width: 85, align: 'center' },
  { title: '创建时间', key: 'createdAt', width: 152, align: 'center', render: r => formatDateTime(r.createdAt) },
  { title: '发送时间', key: 'sentAt', width: 152, align: 'center', render: r => formatDateTime(r.sentAt) || '-' },
  { title: '最近异常', key: 'lastError', minWidth: 160, ellipsis: { tooltip: true }, render: r => r.lastError || '-' }
]);

onMounted(() => {
  void Promise.all([loadDefinitions(), loadInstances(), loadOutbox()]);
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <JpmTabs v-model:value="activeTab" type="line" animated>
      <!-- 页签 1：审批模板与节点权限 -->
      <JpmTabPane name="templates" tab="审批模板与节点权限">
        <div class="template-layout">
          <div class="template-sidebar">
            <div class="sidebar-title">高校基建流程模板（{{ definitions.length }} 套）</div>
            <JpmSpin :show="defLoading">
              <div class="template-list">
                <div
                  v-for="def in definitions"
                  :key="def.id"
                  class="template-item"
                  :class="{ 'is-active': selectedDef?.id === def.id }"
                  @click="selectedDefId = def.id"
                >
                  <div class="template-name">{{ def.name }}</div>
                  <div class="template-meta">
                    <span>{{ BIZ_TYPE_LABELS[def.bizType] || def.bizType }}</span>
                    <span>v{{ def.version }} · {{ def.nodes?.length || 0 }} 节点</span>
                  </div>
                </div>
              </div>
            </JpmSpin>
          </div>

          <div class="template-main">
            <div v-if="selectedDef" class="template-header">
              <div>
                <div class="text-15px font-600 text-#1f2937">{{ selectedDef.name }}</div>
                <div class="text-12.5px text-#606266 mt-4px">
                  模板编码：{{ selectedDef.code }} ｜ 适用业务：{{ BIZ_TYPE_LABELS[selectedDef.bizType] || selectedDef.bizType }}
                  <span v-if="selectedDef.description"> ｜ {{ selectedDef.description }}</span>
                </div>
              </div>
              <JpmButton size="small" :loading="defLoading" @click="loadDefinitions">
                <template #icon><SvgIcon icon="mdi:refresh" /></template>
                刷新模板
              </JpmButton>
            </div>

            <NDataTable
              :columns="nodeColumns"
              :data="selectedNodes"
              :loading="defLoading"
              :bordered="true"
              :single-line="false"
              size="medium"
              :scroll-x="1020"
            />
          </div>
        </div>
      </JpmTabPane>

      <!-- 页签 2：流程监控 -->
      <JpmTabPane name="monitor" tab="流程监控">
        <div class="filter-row">
          <div class="filter-item">
            <span class="filter-label">业务类别：</span>
            <JpmSelect v-model:value="monitorSearch.bizType" :options="BIZ_TYPE_OPTIONS" placeholder="全部业务" clearable class="w-full" />
          </div>
          <div class="filter-item">
            <span class="filter-label">流程状态：</span>
            <JpmSelect v-model:value="monitorSearch.status" :options="INSTANCE_STATUS_OPTIONS" placeholder="全部状态" clearable class="w-full" />
          </div>
          <div class="filter-item">
            <span class="filter-label">关键词：</span>
            <JpmInput v-model:value="monitorSearch.keyword" placeholder="流程号 / 单号 / 标题 / 发起人" clearable />
          </div>
        </div>

        <div class="toolbar-row">
          <JpmButton type="primary" size="small" :loading="monitorLoading" @click="loadInstances">
            <template #icon><SvgIcon icon="mdi:magnify" /></template>
            查询
          </JpmButton>
          <JpmButton size="small" @click="resetMonitorSearch">重置</JpmButton>
        </div>

        <NDataTable
          :columns="monitorColumns"
          :data="filteredInstances"
          :loading="monitorLoading"
          :pagination="monitorPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1540"
        />
      </JpmTabPane>

      <!-- 页签 3：审计推送记录 -->
      <JpmTabPane name="outbox" tab="审计推送记录">
        <div class="infra-grid">
          <div class="infra-card">
            <div class="infra-label">缓存通道状态</div>
            <div class="infra-value" :class="infraStatus.redisEnabled ? 'text-#16a34a' : 'text-#2563eb'">
              {{ infraStatus.redisEnabled ? '集群缓存已启用' : '本地缓存模式' }}
            </div>
            <div class="infra-sub">{{ infraStatus.redisMode }}</div>
          </div>
          <div class="infra-card">
            <div class="infra-label">审计消息通道</div>
            <div class="infra-value" :class="infraStatus.mqEnabled ? 'text-#16a34a' : 'text-#2563eb'">
              {{ infraStatus.mqEnabled ? '消息队列已启用' : '本地可靠投递模式' }}
            </div>
            <div class="infra-sub">{{ infraStatus.mqMode }}</div>
          </div>
          <div class="infra-card">
            <div class="infra-label">待发送事件</div>
            <div class="infra-value text-#d97706">{{ infraStatus.pendingOutboxCount }}</div>
            <div class="infra-sub">等待审计系统接收</div>
          </div>
          <div class="infra-card">
            <div class="infra-label">已发送成功</div>
            <div class="infra-value text-#16a34a">{{ infraStatus.sentOutboxCount }}</div>
            <div class="infra-sub">已同步至审计归档</div>
          </div>
          <div class="infra-card">
            <div class="infra-label">发送失败</div>
            <div class="infra-value text-#dc2626">{{ infraStatus.deadOutboxCount }}</div>
            <div class="infra-sub">需人工排查并补发</div>
          </div>
        </div>

        <div class="toolbar-row">
          <JpmButton v-if="isAdmin" type="primary" size="small" :loading="dispatching" @click="handleDispatchOutbox">
            <template #icon><SvgIcon icon="mdi:send-check" /></template>
            立即补发推送
          </JpmButton>
          <JpmButton size="small" :loading="outboxLoading" @click="loadOutbox">
            <template #icon><SvgIcon icon="mdi:refresh" /></template>
            刷新记录
          </JpmButton>
        </div>

        <NDataTable
          :columns="outboxColumns"
          :data="outboxEvents"
          :loading="outboxLoading"
          :pagination="outboxPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1300"
        />
      </JpmTabPane>
    </JpmTabs>

    <!-- 编辑节点配置弹窗 -->
    <JpmModal v-model:show="editNodeVisible" preset="card" :title="`编辑节点权限 - ${editingNode?.nodeName || ''}`" class="w-560px">
      <JpmForm label-placement="left" :label-width="110">
        <JpmFormItem label="审批方式">
          <JpmSelect v-model:value="editNodeForm.approvalMode" :options="MODE_OPTIONS" />
        </JpmFormItem>
        <JpmFormItem label="办理处室">
          <JpmSelect v-model:value="editNodeForm.assigneeRoles" multiple :options="ROLE_OPTIONS" placeholder="请选择办理处室" />
        </JpmFormItem>
        <JpmFormItem label="最小触发金额">
          <JpmInputNumber v-model:value="editNodeForm.minAmount" :min="0" :step="10000" clearable placeholder="留空表示不设下限" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="最大触发金额">
          <JpmInputNumber v-model:value="editNodeForm.maxAmount" :min="0" :step="10000" clearable placeholder="留空表示不设上限" class="w-full" />
        </JpmFormItem>
        <JpmFormItem label="可填业务字段">
          <JpmSelect
            v-model:value="editNodeForm.editableFields"
            multiple
            clearable
            :options="EDITABLE_FIELD_OPTIONS"
            placeholder="留空表示仅填写审批意见"
          />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="editNodeVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="editNodeSubmitting" @click="handleSaveNode">保存配置</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 更换办理人弹窗 -->
    <JpmModal v-model:show="reassignVisible" preset="card" title="更换在办节点办理处室" class="w-520px">
      <JpmForm label-placement="left" :label-width="100">
        <JpmFormItem label="流程事项">
          <span>{{ reassignInstance?.title }}（{{ reassignInstance?.instanceNo }}）</span>
        </JpmFormItem>
        <JpmFormItem label="当前在办任务">
          <JpmSelect v-model:value="reassignForm.taskId" :options="reassignTaskOptions" placeholder="请选择在办任务" />
        </JpmFormItem>
        <JpmFormItem label="转交目标处室">
          <JpmSelect v-model:value="reassignForm.targetRole" :options="ROLE_OPTIONS" placeholder="请选择接办处室" />
        </JpmFormItem>
        <JpmFormItem label="转办说明">
          <JpmInput v-model:value="reassignForm.comment" type="textarea" :rows="2" placeholder="请说明调整办理处室的原因" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="reassignVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="reassignSubmitting" @click="handleReassignSubmit">确认转办</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 强制作废弹窗 -->
    <JpmModal v-model:show="voidVisible" preset="card" title="强制作废审批流程" class="w-480px">
      <JpmAlert type="error" :bordered="false" class="mb-12px">
        作废后该审批流程将立即终止，所有在办任务自动取消，请谨慎操作。
      </JpmAlert>
      <JpmForm label-placement="top">
        <JpmFormItem :label="`作废事项：${voidInstance?.title || ''}`">
          <JpmInput v-model:value="voidComment" type="textarea" :rows="3" placeholder="请输入强制作废的具体原因" />
        </JpmFormItem>
      </JpmForm>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="voidVisible = false">取消</JpmButton>
          <JpmButton type="error" :loading="voidSubmitting" @click="handleVoidSubmit">确认作废</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 流程详情抽屉 -->
    <JpmDrawer v-model:show="detailDrawerVisible" :width="780">
      <JpmDrawerContent title="流程审批监控详情" closable>
        <JpmSpin :show="detailLoading">
          <WorkflowProgressBar :detail="activeDetail" />
          <div v-if="activeDetail" class="mt-16px flex justify-end">
            <JpmButton type="primary" size="small" @click="printModalVisible = true">
              <template #icon><SvgIcon icon="mdi:printer" /></template>
              预览并打印会签单
            </JpmButton>
          </div>
        </JpmSpin>
      </JpmDrawerContent>
    </JpmDrawer>

    <!-- 会签单打印弹窗 -->
    <CountersignPrintModal v-model:show="printModalVisible" :detail="activeDetail" />
  </JpmCard>
</template>

<style scoped>
.template-layout {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 16px;
  align-items: start;
}
@media (max-width: 960px) {
  .template-layout {
    grid-template-columns: 1fr;
  }
}
.template-sidebar {
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  background: #fafafa;
  padding: 10px;
}
.sidebar-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  padding: 4px 6px 10px;
  border-bottom: 1px solid #ebeef5;
  margin-bottom: 8px;
}
.template-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.template-item {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 5px;
  padding: 9px 10px;
  cursor: pointer;
  transition: all 0.15s ease;
}
.template-item:hover {
  border-color: #93c5fd;
}
.template-item.is-active {
  border-color: #2b85f5;
  background: #eff6ff;
}
.template-name {
  font-size: 13px;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 4px;
}
.template-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11.5px;
  color: #6b7280;
}
.template-main {
  min-width: 0;
}
.template-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  padding: 10px 14px;
  background: #f8fafc;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
}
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
.infra-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(150px, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}
@media (max-width: 1100px) {
  .infra-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
.infra-card {
  background: #f8fafc;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 12px 14px;
}
.infra-label {
  font-size: 12px;
  color: #606266;
  margin-bottom: 6px;
}
.infra-value {
  font-size: 18px;
  font-weight: 700;
  margin-bottom: 4px;
}
.infra-sub {
  font-size: 11.5px;
  color: #909399;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f7f8fa;
  color: #333;
  font-weight: 600;
}
</style>

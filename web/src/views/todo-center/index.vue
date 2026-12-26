<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import type { PaginationProps } from 'naive-ui';
import {
  approveWfTaskApi,
  communicateWfTaskApi,
  fetchCcListApi,
  fetchDoneCoordinationsApi,
  fetchDoneTasksApi,
  fetchPendingCoordinationsApi,
  fetchSentInstancesApi,
  fetchTodoTasksApi,
  fetchWfInstanceDetailApi,
  markCcReadApi,
  rejectWfTaskApi,
  replyCoordinationApi,
  returnWfTaskApi,
  type WfCcVO,
  type WfCoordinationVO,
  type WfInstanceDetailVO,
  type WfInstanceVO,
  type WfTaskVO
} from '@/service/api/campus';
import WorkflowProgressBar from '@/components/campus/WorkflowProgressBar.vue';
import CountersignPrintModal from '@/components/campus/CountersignPrintModal.vue';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { DEMO_ROLES, useAuthStore } from '@/store/modules/auth';
import { $jpm } from '@/components/jpmUi';
import { formatDateTime, formatYuan, renderUserAvatarCell } from '@/utils/common';

defineOptions({ name: 'todo-center' });

const authStore = useAuthStore();

const activeTab = ref('todo');
const loading = ref(false);
const keyword = ref('');
const bizTypeFilter = ref<string | null>(null);

const todoList = ref<WfTaskVO[]>([]);
const doneList = ref<WfTaskVO[]>([]);
const pendingCoordList = ref<WfCoordinationVO[]>([]);
const doneCoordList = ref<WfCoordinationVO[]>([]);
const ccList = ref<WfCcVO[]>([]);
const sentList = ref<WfInstanceVO[]>([]);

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

const INSTANCE_STATUS_MAP: Record<string, { label: string; color: string }> = {
  RUNNING: { label: '会签审批中', color: '#2b85f5' },
  APPROVED: { label: '已审定通过', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  RETURNED: { label: '已退回', color: '#d97706' },
  WITHDRAWN: { label: '已撤回', color: '#6b7280' },
  VOIDED: { label: '已作废', color: '#909399' }
};

const TASK_STATUS_MAP: Record<string, { label: string; color: string }> = {
  PENDING: { label: '待办理', color: '#2b85f5' },
  COMMUNICATING: { label: '沟通挂起中', color: '#d97706' },
  APPROVED: { label: '已同意', color: '#16a34a' },
  REJECTED: { label: '已驳回', color: '#dc2626' },
  RETURNED: { label: '已退回', color: '#ea580c' },
  CANCELED: { label: '已取消', color: '#9ca3af' }
};

const FIELD_META: Record<
  string,
  {
    label: string;
    type: 'number' | 'text' | 'textarea' | 'select' | 'date';
    placeholder?: string;
    options?: { label: string; value: string }[];
    min?: number;
    max?: number;
    step?: number;
  }
> = {
  needAuditConfirm: {
    label: '是否需要审计确认',
    type: 'select',
    options: [{ label: '是', value: '1' }, { label: '否', value: '0' }]
  },
  assessedAmount: { label: '投控测算金额（元）', type: 'number', placeholder: '请输入投控测算金额', min: 0, step: 1000 },
  approvedAmount: { label: '核定金额（元）', type: 'number', placeholder: '请输入核定金额', min: 0, step: 1000 },
  deductReason: { label: '核减理由', type: 'textarea', placeholder: '如有核减请说明核减依据与理由' },
  fundSource: {
    label: '资金来源',
    type: 'select',
    placeholder: '请选择资金来源',
    options: [
      { label: '财政资金', value: 'FISCAL' },
      { label: '学校自筹', value: 'SELF_FUNDED' }
    ]
  },
  prelimAmount: { label: '初审造价（元）', type: 'number', placeholder: '请输入初审造价金额', min: 0, step: 1000 },
  auditFeedback: { label: '审计意见', type: 'textarea', placeholder: '请填写审计核查意见' },
  retentionRate: { label: '质保金比例（%）', type: 'number', placeholder: '例如 3 或 5', min: 0, max: 100, step: 0.5 },
  retentionDueDate: { label: '质保金到期日', type: 'date', placeholder: '请选择质保金到期日期' },
  conclusion: {
    label: '验收结论',
    type: 'select',
    placeholder: '请选择验收结论',
    options: [
      { label: '验收通过', value: 'PASS' },
      { label: '限期整改', value: 'RECTIFY' }
    ]
  },
  rectifications: { label: '整改项清单', type: 'textarea', placeholder: '如有需整改事项请逐条说明' }
};

function getRoleLabel(role: string) {
  return ROLE_LABELS[role] || role;
}

function getBizTypeLabel(bizType?: string) {
  if (!bizType) return '-';
  return BIZ_TYPE_LABELS[bizType] || bizType;
}

function renderTabTitle(label: string, count: number, highlight = false) {
  return () =>
    h('span', { class: 'inline-flex items-center gap-6px' }, [
      h('span', label),
      h(
        'span',
        {
          style: {
            fontSize: '11px',
            lineHeight: '16px',
            padding: '0 6px',
            borderRadius: '10px',
            fontWeight: 600,
            backgroundColor: count > 0 ? (highlight ? '#ef4444' : '#e8f1ff') : '#f3f4f6',
            color: count > 0 ? (highlight ? '#fff' : '#2563eb') : '#9ca3af'
          }
        },
        String(count)
      )
    ]);
}

const unreadCcCount = computed(() => ccList.value.filter(c => !c.readFlag).length);

function makePagination(): PaginationProps {
  return reactive<PaginationProps>({
    page: 1,
    pageSize: 10,
    showSizePicker: true,
    pageSizes: [10, 20, 50],
    prefix: info => `共有 ${info.itemCount} 条数据`
  });
}

const todoPagination = makePagination();
const donePagination = makePagination();
const pendingCoordPagination = makePagination();
const doneCoordPagination = makePagination();
const ccPagination = makePagination();
const sentPagination = makePagination();

function matchKeyword(texts: (string | null | undefined)[]) {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) return true;
  return texts.some(t => (t || '').toLowerCase().includes(kw));
}

const filteredTodo = computed(() =>
  todoList.value.filter(item => {
    if (bizTypeFilter.value && item.bizType !== bizTypeFilter.value) return false;
    return matchKeyword([item.instanceNo, item.bizNo, item.title, item.nodeName, item.initiatorName]);
  })
);

const filteredDone = computed(() =>
  doneList.value.filter(item => {
    if (bizTypeFilter.value && item.bizType !== bizTypeFilter.value) return false;
    return matchKeyword([item.instanceNo, item.bizNo, item.title, item.nodeName, item.actionComment]);
  })
);

const filteredPendingCoord = computed(() =>
  pendingCoordList.value.filter(item =>
    matchKeyword([item.bizNo, item.title, item.requesterName, item.requestComment])
  )
);

const filteredDoneCoord = computed(() =>
  doneCoordList.value.filter(item =>
    matchKeyword([item.bizNo, item.title, item.requesterName, item.requestComment, item.feedbackComment])
  )
);

const filteredCc = computed(() =>
  ccList.value.filter(item => {
    if (bizTypeFilter.value && item.bizType !== bizTypeFilter.value) return false;
    return matchKeyword([item.bizNo, item.title, item.senderName]);
  })
);

const filteredSent = computed(() =>
  sentList.value.filter(item => {
    if (bizTypeFilter.value && item.bizType !== bizTypeFilter.value) return false;
    return matchKeyword([item.instanceNo, item.bizNo, item.title, item.currentNodeName]);
  })
);

let loadVersion = 0;
async function loadAll() {
  const version = ++loadVersion;
  loading.value = true;
  try {
    const [todoRes, doneRes, pCoordRes, dCoordRes, ccRes, sentRes] = await Promise.allSettled([
      fetchTodoTasksApi(),
      fetchDoneTasksApi(),
      fetchPendingCoordinationsApi(),
      fetchDoneCoordinationsApi(),
      fetchCcListApi(),
      fetchSentInstancesApi()
    ]);
    if (version !== loadVersion) return;
    todoList.value = todoRes.status === 'fulfilled' ? todoRes.value || [] : [];
    doneList.value = doneRes.status === 'fulfilled' ? doneRes.value || [] : [];
    pendingCoordList.value = pCoordRes.status === 'fulfilled' ? pCoordRes.value || [] : [];
    doneCoordList.value = dCoordRes.status === 'fulfilled' ? dCoordRes.value || [] : [];
    ccList.value = ccRes.status === 'fulfilled' ? ccRes.value || [] : [];
    sentList.value = sentRes.status === 'fulfilled' ? sentRes.value || [] : [];
    const failed = [todoRes, doneRes, pCoordRes, dCoordRes, ccRes, sentRes].find(item => item.status === 'rejected');
    if (failed?.status === 'rejected') throw failed.reason;
  } catch (err: any) {
    $jpm.$message.error(err?.message || '加载待办数据失败');
  } finally {
    if (version === loadVersion) loading.value = false;
  }
}

function handleReset() {
  keyword.value = '';
  bizTypeFilter.value = null;
}

/* ==================== 会签进度抽屉 & 会签单打印 ==================== */
const progressVisible = ref(false);
const printVisible = ref(false);
const activeDetail = ref<WfInstanceDetailVO | null>(null);
const detailLoading = ref(false);

async function openProgress(instanceId: number) {
  progressVisible.value = true;
  detailLoading.value = true;
  activeDetail.value = null;
  try {
    activeDetail.value = await fetchWfInstanceDetailApi(instanceId);
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取会签进度失败');
  } finally {
    detailLoading.value = false;
  }
}

async function openPrint(instanceId: number) {
  detailLoading.value = true;
  try {
    activeDetail.value = await fetchWfInstanceDetailApi(instanceId);
    printVisible.value = true;
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取会签单数据失败');
  } finally {
    detailLoading.value = false;
  }
}

/* ==================== 办理弹窗 ==================== */
const handleModalVisible = ref(false);
const activeTask = ref<WfTaskVO | null>(null);
const handleDetail = ref<WfInstanceDetailVO | null>(null);
const handleSubmitting = ref(false);
const handleComment = ref('');
const handleCcRoles = ref<string[]>([]);
const dynamicFieldValues = reactive<Record<string, any>>({});

const showCoordBox = ref(false);
const coordTargetRoles = ref<string[]>([]);
const coordComment = ref('');

function parseEditableFields(raw: string | null): string[] {
  if (!raw) return [];
  const trimmed = raw.trim();
  if (!trimmed) return [];
  if (trimmed.startsWith('[')) {
    try {
      const arr = JSON.parse(trimmed);
      if (Array.isArray(arr)) return arr.map(s => String(s).trim()).filter(Boolean);
    } catch {
      // 忽略解析异常，回退逗号拆分
    }
  }
  return trimmed
    .split(/[,，]/)
    .map(s => s.trim())
    .filter(Boolean);
}

const activeEditableFields = computed(() => parseEditableFields(activeTask.value?.editableFields || null));

async function openHandleModal(task: WfTaskVO) {
  activeTask.value = task;
  handleDetail.value = null;
  handleComment.value = '';
  handleCcRoles.value = [];
  showCoordBox.value = false;
  coordTargetRoles.value = [];
  coordComment.value = '';
  Object.keys(dynamicFieldValues).forEach(k => delete dynamicFieldValues[k]);

  const fields = parseEditableFields(task.editableFields);
  let preset: Record<string, any> = {};
  if (task.fieldPayload) {
    try {
      preset = JSON.parse(task.fieldPayload) || {};
    } catch {
      preset = {};
    }
  }
  for (const field of fields) {
    if (preset[field] !== undefined && preset[field] !== null) {
      dynamicFieldValues[field] = preset[field];
    } else if (field === 'fundSource') {
      dynamicFieldValues[field] = null;
    } else if (field === 'conclusion') {
      dynamicFieldValues[field] = 'PASS';
    } else if (field === 'retentionRate' || (field === 'approvedAmount' && task.bizType === 'SETTLEMENT_APPROVAL')) {
      dynamicFieldValues[field] = null;
    } else if (['assessedAmount', 'approvedAmount', 'prelimAmount'].includes(field)) {
      dynamicFieldValues[field] = task.amount ?? null;
    } else {
      dynamicFieldValues[field] = null;
    }
  }

  handleModalVisible.value = true;
  try {
    handleDetail.value = await fetchWfInstanceDetailApi(task.instanceId);
  } catch (err: any) {
    $jpm.$message.error(err?.message || '获取流程上下文失败');
  }
}

function buildFieldValuesPayload() {
  const out: Record<string, any> = {};
  for (const key of activeEditableFields.value) {
    const val = dynamicFieldValues[key];
    if (val !== null && val !== undefined && val !== '') {
      out[key] = val;
    }
  }
  return out;
}

async function handleApprove() {
  if (!activeTask.value) return;
  handleSubmitting.value = true;
  try {
    await approveWfTaskApi(activeTask.value.id, {
      comment: handleComment.value.trim() || '同意',
      fieldValues: buildFieldValuesPayload(),
      ccRoles: handleCcRoles.value
    });
    $jpm.$message.success('已同意并提交至下一环节');
    handleModalVisible.value = false;
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '提交审批失败');
  } finally {
    handleSubmitting.value = false;
  }
}

async function handleReject() {
  if (!activeTask.value) return;
  if (!handleComment.value.trim()) {
    $jpm.$message.warning('驳回（一票否决）请填写驳回意见');
    return;
  }
  handleSubmitting.value = true;
  try {
    await rejectWfTaskApi(activeTask.value.id, { comment: handleComment.value.trim() });
    $jpm.$message.success('已驳回该审批事项');
    handleModalVisible.value = false;
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '驳回操作失败');
  } finally {
    handleSubmitting.value = false;
  }
}

async function handleReturn(target: 'PREVIOUS' | 'INITIATOR') {
  if (!activeTask.value) return;
  if (!handleComment.value.trim()) {
    $jpm.$message.warning('退回操作请填写退回原因');
    return;
  }
  handleSubmitting.value = true;
  try {
    await returnWfTaskApi(activeTask.value.id, {
      returnTarget: target,
      comment: handleComment.value.trim()
    });
    $jpm.$message.success(target === 'PREVIOUS' ? '已退回上一审批节点' : '已退回发起人重新修改');
    handleModalVisible.value = false;
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '退回操作失败');
  } finally {
    handleSubmitting.value = false;
  }
}

async function handleCommunicateSubmit() {
  if (!activeTask.value) return;
  if (coordTargetRoles.value.length === 0) {
    $jpm.$message.warning('请至少选择一个征询处室');
    return;
  }
  if (!coordComment.value.trim()) {
    $jpm.$message.warning('请填写沟通征询说明');
    return;
  }
  handleSubmitting.value = true;
  try {
    await communicateWfTaskApi(activeTask.value.id, {
      targetRoles: coordTargetRoles.value,
      comment: coordComment.value.trim()
    });
    $jpm.$message.success('已发起跨部门沟通会签，当前任务挂起等待反馈');
    handleModalVisible.value = false;
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '发起沟通失败');
  } finally {
    handleSubmitting.value = false;
  }
}

/* ==================== 待反馈回复弹窗 ==================== */
const replyVisible = ref(false);
const activeCoord = ref<WfCoordinationVO | null>(null);
const replyComment = ref('');
const replySubmitting = ref(false);

function openReplyModal(row: WfCoordinationVO) {
  activeCoord.value = row;
  replyComment.value = '';
  replyVisible.value = true;
}

async function handleReplySubmit() {
  if (!activeCoord.value) return;
  if (!replyComment.value.trim()) {
    $jpm.$message.warning('请填写反馈意见');
    return;
  }
  replySubmitting.value = true;
  try {
    await replyCoordinationApi(activeCoord.value.id, {
      feedbackComment: replyComment.value.trim()
    });
    $jpm.$message.success('已提交反馈意见，主办理任务已自动解挂');
    replyVisible.value = false;
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '提交反馈失败');
  } finally {
    replySubmitting.value = false;
  }
}

/* ==================== 抄送已阅 ==================== */
async function handleMarkRead(row: WfCcVO) {
  try {
    await markCcReadApi(row.id);
    $jpm.$message.success('已标记为已阅');
    await loadAll();
  } catch (err: any) {
    $jpm.$message.error(err?.message || '标记已阅失败');
  }
}

/* ==================== 6 个表格列定义（全部支持拖拽表头） ==================== */
const todoColumns = useDraggableColumns<WfTaskVO>('todo_center_todo', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '业务类别', key: 'bizType', width: 120, align: 'center', render: r => getBizTypeLabel(r.bizType) },
  { title: '业务单号', key: 'bizNo', width: 135, align: 'center', render: r => r.bizNo || r.instanceNo || '-' },
  { title: '审批事项', key: 'title', minWidth: 220, ellipsis: { tooltip: true } },
  { title: '当前节点', key: 'nodeName', width: 140, ellipsis: { tooltip: true } },
  {
    title: '涉及金额(元)',
    key: 'amount',
    width: 130,
    align: 'right',
    render: r => (r.amount && r.amount > 0 ? formatYuan(r.amount) : '-')
  },
  { title: '发起人', key: 'initiatorName', width: 115, align: 'center', render: r => renderUserAvatarCell(r.initiatorName) },
  {
    title: '任务状态',
    key: 'status',
    width: 105,
    align: 'center',
    render: r => {
      const st = TASK_STATUS_MAP[r.status] || { label: r.status, color: '#606266' };
      return h('span', { style: { color: st.color, fontSize: '13px', fontWeight: 500 } }, st.label);
    }
  },
  { title: '到达时间', key: 'createdAt', width: 155, align: 'center', render: r => formatDateTime(r.createdAt) },
  {
    title: '操作',
    key: 'actions',
    width: 185,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h(
          'a',
          {
            class: 'text-#2b85f5 font-600 cursor-pointer hover:underline',
            onClick: () => openHandleModal(row)
          },
          row.status === 'COMMUNICATING' ? '查看/办理' : '办理'
        ),
        h(
          'a',
          {
            class: 'text-#2b85f5 cursor-pointer hover:underline',
            onClick: () => openProgress(row.instanceId)
          },
          '会签进度'
        ),
        h(
          'a',
          {
            class: 'text-#646cff cursor-pointer hover:underline',
            onClick: () => openPrint(row.instanceId)
          },
          '会签单'
        )
      ]);
    }
  }
]);

const doneColumns = useDraggableColumns<WfTaskVO>('todo_center_done', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '业务类别', key: 'bizType', width: 120, align: 'center', render: r => getBizTypeLabel(r.bizType) },
  { title: '业务单号', key: 'bizNo', width: 135, align: 'center', render: r => r.bizNo || r.instanceNo || '-' },
  { title: '审批事项', key: 'title', minWidth: 210, ellipsis: { tooltip: true } },
  { title: '办理节点', key: 'nodeName', width: 135, ellipsis: { tooltip: true } },
  {
    title: '办理结果',
    key: 'status',
    width: 95,
    align: 'center',
    render: r => {
      const st = TASK_STATUS_MAP[r.status] || { label: r.status, color: '#606266' };
      return h('span', { style: { color: st.color, fontSize: '13px', fontWeight: 500 } }, st.label);
    }
  },
  { title: '签批意见', key: 'actionComment', minWidth: 160, ellipsis: { tooltip: true }, render: r => r.actionComment || '-' },
  { title: '办理时间', key: 'handledAt', width: 155, align: 'center', render: r => formatDateTime(r.handledAt) || '-' },
  {
    title: '操作',
    key: 'actions',
    width: 140,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openProgress(row.instanceId) }, '会签进度'),
        h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openPrint(row.instanceId) }, '会签单')
      ]);
    }
  }
]);

const pendingCoordColumns = useDraggableColumns<WfCoordinationVO>('todo_center_pending_coord', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '业务单号', key: 'bizNo', width: 140, align: 'center' },
  { title: '关联事项', key: 'title', minWidth: 210, ellipsis: { tooltip: true } },
  { title: '发起征询人', key: 'requesterName', width: 120, align: 'center', render: r => renderUserAvatarCell(r.requesterName) },
  { title: '征询说明', key: 'requestComment', minWidth: 220, ellipsis: { tooltip: true } },
  { title: '发起时间', key: 'createdAt', width: 155, align: 'center', render: r => formatDateTime(r.createdAt) },
  {
    title: '操作',
    key: 'actions',
    width: 165,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h('a', { class: 'text-#2b85f5 font-600 cursor-pointer hover:underline', onClick: () => openReplyModal(row) }, '提交反馈'),
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openProgress(row.instanceId) }, '会签进度')
      ]);
    }
  }
]);

const doneCoordColumns = useDraggableColumns<WfCoordinationVO>('todo_center_done_coord', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '业务单号', key: 'bizNo', width: 140, align: 'center' },
  { title: '关联事项', key: 'title', minWidth: 200, ellipsis: { tooltip: true } },
  { title: '发起征询人', key: 'requesterName', width: 120, align: 'center', render: r => renderUserAvatarCell(r.requesterName) },
  { title: '征询说明', key: 'requestComment', minWidth: 180, ellipsis: { tooltip: true } },
  { title: '反馈意见', key: 'feedbackComment', minWidth: 180, ellipsis: { tooltip: true }, render: r => r.feedbackComment || '-' },
  { title: '反馈时间', key: 'repliedAt', width: 155, align: 'center', render: r => formatDateTime(r.repliedAt) || '-' },
  {
    title: '操作',
    key: 'actions',
    width: 140,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openProgress(row.instanceId) }, '会签进度'),
        h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openPrint(row.instanceId) }, '会签单')
      ]);
    }
  }
]);

const ccColumns = useDraggableColumns<WfCcVO>('todo_center_cc', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '业务类别', key: 'bizType', width: 120, align: 'center', render: r => getBizTypeLabel(r.bizType) },
  { title: '业务单号', key: 'bizNo', width: 140, align: 'center' },
  { title: '抄送事项', key: 'title', minWidth: 220, ellipsis: { tooltip: true } },
  { title: '抄送发起人', key: 'senderName', width: 120, align: 'center', render: r => renderUserAvatarCell(r.senderName) },
  {
    title: '阅读状态',
    key: 'readFlag',
    width: 90,
    align: 'center',
    render: r =>
      h(
        'span',
        { style: { color: r.readFlag ? '#16a34a' : '#d97706', fontSize: '13px', fontWeight: 500 } },
        r.readFlag ? '已阅' : '未阅'
      )
  },
  { title: '抄送时间', key: 'createdAt', width: 155, align: 'center', render: r => formatDateTime(r.createdAt) },
  {
    title: '操作',
    key: 'actions',
    width: 195,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        !row.readFlag
          ? h('a', { class: 'text-#16a34a font-600 cursor-pointer hover:underline', onClick: () => handleMarkRead(row) }, '标记已阅')
          : h('span', { class: 'text-#c0c4cc' }, '已阅'),
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openProgress(row.instanceId) }, '会签进度'),
        h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openPrint(row.instanceId) }, '会签单')
      ]);
    }
  }
]);

const sentColumns = useDraggableColumns<WfInstanceVO>('todo_center_sent', [
  { title: '序号', key: 'idx', width: 58, align: 'center', render: (_r, i) => i + 1 },
  { title: '流程编号', key: 'instanceNo', width: 150, align: 'center' },
  { title: '业务类别', key: 'bizType', width: 120, align: 'center', render: r => getBizTypeLabel(r.bizType) },
  { title: '业务单号', key: 'bizNo', width: 135, align: 'center' },
  { title: '事项标题', key: 'title', minWidth: 210, ellipsis: { tooltip: true } },
  {
    title: '涉及金额(元)',
    key: 'amount',
    width: 130,
    align: 'right',
    render: r => (r.amount && r.amount > 0 ? formatYuan(r.amount) : '-')
  },
  { title: '当前环节', key: 'currentNodeName', width: 135, ellipsis: { tooltip: true }, render: r => r.currentNodeName || '-' },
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
  { title: '发起时间', key: 'createdAt', width: 155, align: 'center', render: r => formatDateTime(r.createdAt) },
  {
    title: '操作',
    key: 'actions',
    width: 140,
    align: 'center',
    fixed: 'right',
    render(row) {
      return h('div', { class: 'flex items-center justify-center gap-12px text-13px' }, [
        h('a', { class: 'text-#2b85f5 cursor-pointer hover:underline', onClick: () => openProgress(row.id) }, '会签进度'),
        h('a', { class: 'text-#646cff cursor-pointer hover:underline', onClick: () => openPrint(row.id) }, '会签单')
      ]);
    }
  }
]);

watch(
  () => authStore.activeRoleCode,
  () => {
    handleModalVisible.value = false;
    progressVisible.value = false;
    printVisible.value = false;
    activeDetail.value = null;
    handleDetail.value = null;
    activeTask.value = null;
    void loadAll();
  }
);

onMounted(() => {
  void loadAll();
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <!-- 顶部当前岗位提示条 -->
    <div class="role-banner">
      <div class="role-banner-left">
        <span class="role-dot" />
        <span class="text-13.5px text-#1f2937">
          当前办理岗位：<strong>{{ authStore.userInfo.userName }}</strong>
        </span>
        <span class="role-tip">
          请按当前岗位办理会签、沟通征询和抄送阅办。
        </span>
      </div>
      <JpmButton size="small" :loading="loading" @click="loadAll">
        <template #icon><SvgIcon icon="mdi:refresh" /></template>
        刷新待办
      </JpmButton>
    </div>

    <!-- 筛选行 -->
    <div class="filter-row">
      <div class="filter-item">
        <span class="filter-label">业务类别：</span>
        <JpmSelect
          v-model:value="bizTypeFilter"
          :options="BIZ_TYPE_OPTIONS"
          placeholder="全部业务"
          clearable
          class="w-full"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">关键词：</span>
        <JpmInput v-model:value="keyword" placeholder="单号 / 事项标题 / 发起人" clearable />
      </div>
      <div class="filter-actions">
        <JpmButton type="primary" size="small" :loading="loading" @click="loadAll">
          <template #icon><SvgIcon icon="mdi:magnify" /></template>
          查询
        </JpmButton>
        <JpmButton size="small" @click="handleReset">重置</JpmButton>
      </div>
    </div>

    <!-- 6 个原生页签 -->
    <JpmTabs v-model:value="activeTab" type="line" animated>
      <JpmTabPane name="todo" :tab="renderTabTitle('待办流程', todoList.length, todoList.length > 0)">
        <NDataTable
          :columns="todoColumns"
          :data="filteredTodo"
          :loading="loading"
          :pagination="todoPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1360"
        />
      </JpmTabPane>

      <JpmTabPane name="done" :tab="renderTabTitle('已办流程', doneList.length)">
        <NDataTable
          :columns="doneColumns"
          :data="filteredDone"
          :loading="loading"
          :pagination="donePagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1280"
        />
      </JpmTabPane>

      <JpmTabPane name="pendingCoord" :tab="renderTabTitle('待反馈流程', pendingCoordList.length, pendingCoordList.length > 0)">
        <NDataTable
          :columns="pendingCoordColumns"
          :data="filteredPendingCoord"
          :loading="loading"
          :pagination="pendingCoordPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1140"
        />
      </JpmTabPane>

      <JpmTabPane name="doneCoord" :tab="renderTabTitle('已反馈流程', doneCoordList.length)">
        <NDataTable
          :columns="doneCoordColumns"
          :data="filteredDoneCoord"
          :loading="loading"
          :pagination="doneCoordPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1240"
        />
      </JpmTabPane>

      <JpmTabPane name="cc" :tab="renderTabTitle('抄送', unreadCcCount > 0 ? unreadCcCount : ccList.length, unreadCcCount > 0)">
        <NDataTable
          :columns="ccColumns"
          :data="filteredCc"
          :loading="loading"
          :pagination="ccPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1240"
        />
      </JpmTabPane>

      <JpmTabPane name="sent" :tab="renderTabTitle('已发', sentList.length)">
        <NDataTable
          :columns="sentColumns"
          :data="filteredSent"
          :loading="loading"
          :pagination="sentPagination"
          :bordered="true"
          :single-line="false"
          size="medium"
          :scroll-x="1360"
        />
      </JpmTabPane>
    </JpmTabs>

    <!-- 办理弹窗 -->
    <JpmModal
      v-model:show="handleModalVisible"
      preset="card"
      :title="`会签办理 - ${activeTask?.nodeName || ''}`"
      class="w-860px max-w-95vw"
    >
      <div v-if="activeTask" class="flex flex-col gap-14px">
        <JpmAlert v-if="activeTask.status === 'COMMUNICATING'" type="warning" :bordered="false">
          当前任务已发起跨部门沟通征询，处于挂起状态。受询处室提交反馈后将自动解挂，您亦可查看最新会签进度。
        </JpmAlert>

        <WorkflowProgressBar :detail="handleDetail" />

        <!-- 本节点专属可填业务字段 -->
        <div v-if="activeEditableFields.length > 0" class="biz-fields-box">
          <div class="section-subtitle">本环节专属核定信息</div>
          <JpmForm label-placement="left" :label-width="136">
            <JpmFormItem
              v-for="fieldKey in activeEditableFields"
              :key="fieldKey"
              :label="FIELD_META[fieldKey]?.label || fieldKey"
            >
              <JpmInputNumber
                v-if="FIELD_META[fieldKey]?.type === 'number'"
                v-model:value="dynamicFieldValues[fieldKey]"
                :min="FIELD_META[fieldKey].min"
                :max="FIELD_META[fieldKey].max"
                :step="FIELD_META[fieldKey].step || 1"
                :placeholder="FIELD_META[fieldKey].placeholder"
                class="w-full"
              />
              <JpmSelect
                v-else-if="FIELD_META[fieldKey]?.type === 'select'"
                v-model:value="dynamicFieldValues[fieldKey]"
                :options="FIELD_META[fieldKey].options || []"
                :placeholder="FIELD_META[fieldKey].placeholder"
              />
              <JpmDatePicker
                v-else-if="FIELD_META[fieldKey]?.type === 'date'"
                v-model:formatted-value="dynamicFieldValues[fieldKey]"
                type="date"
                value-format="yyyy-MM-dd"
                :placeholder="FIELD_META[fieldKey].placeholder"
                class="w-full"
              />
              <JpmInput
                v-else-if="FIELD_META[fieldKey]?.type === 'textarea'"
                v-model:value="dynamicFieldValues[fieldKey]"
                type="textarea"
                :rows="2"
                :placeholder="FIELD_META[fieldKey].placeholder"
              />
              <JpmInput
                v-else
                v-model:value="dynamicFieldValues[fieldKey]"
                :placeholder="`请输入${FIELD_META[fieldKey]?.label || fieldKey}`"
              />
            </JpmFormItem>
          </JpmForm>
        </div>

        <!-- 审批意见与抄送 -->
        <div class="opinion-box">
          <div class="section-subtitle">审批意见与抄送</div>
          <JpmForm label-placement="left" :label-width="100">
            <JpmFormItem label="审批意见">
              <JpmInput
                v-model:value="handleComment"
                type="textarea"
                :rows="3"
                placeholder="请输入审批意见（同意时可留空默认“同意”，驳回或退回时请说明具体原因）"
              />
            </JpmFormItem>
            <JpmFormItem label="抄送处室">
              <JpmSelect
                v-model:value="handleCcRoles"
                multiple
                clearable
                :options="ROLE_OPTIONS"
                placeholder="可选：审批通过时同步抄送相关处室知悉"
              />
            </JpmFormItem>
          </JpmForm>
        </div>

        <!-- 发起沟通会签内联区 -->
        <div v-if="showCoordBox" class="coord-inline-box">
          <div class="section-subtitle text-#b45309">发起跨部门沟通会签</div>
          <JpmForm label-placement="left" :label-width="100">
            <JpmFormItem label="征询处室">
              <JpmSelect
                v-model:value="coordTargetRoles"
                multiple
                :options="ROLE_OPTIONS"
                placeholder="请选择需要征询意见的职能处室"
              />
            </JpmFormItem>
            <JpmFormItem label="征询说明">
              <JpmInput
                v-model:value="coordComment"
                type="textarea"
                :rows="2"
                placeholder="请说明需对方处室协助核实或反馈的具体问题"
              />
            </JpmFormItem>
          </JpmForm>
          <div class="flex justify-end gap-8px">
            <JpmButton size="small" @click="showCoordBox = false">取消沟通</JpmButton>
            <JpmButton type="warning" size="small" :loading="handleSubmitting" @click="handleCommunicateSubmit">
              确认发送沟通征询
            </JpmButton>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="flex flex-wrap items-center justify-between gap-8px">
          <div class="flex flex-wrap gap-8px">
            <JpmButton
              type="warning"
              secondary
              :disabled="handleSubmitting || activeTask?.status === 'COMMUNICATING'"
              @click="showCoordBox = !showCoordBox"
            >
              发起沟通会签
            </JpmButton>
            <JpmButton
              :disabled="handleSubmitting || activeTask?.status === 'COMMUNICATING'"
              @click="handleReturn('PREVIOUS')"
            >
              退回上一节点
            </JpmButton>
            <JpmButton
              :disabled="handleSubmitting || activeTask?.status === 'COMMUNICATING'"
              @click="handleReturn('INITIATOR')"
            >
              退回发起人
            </JpmButton>
          </div>
          <div class="flex gap-8px">
            <JpmButton @click="handleModalVisible = false">关闭</JpmButton>
            <JpmButton
              type="error"
              :loading="handleSubmitting"
              :disabled="activeTask?.status === 'COMMUNICATING'"
              @click="handleReject"
            >
              驳回（一票否决）
            </JpmButton>
            <JpmButton
              type="primary"
              :loading="handleSubmitting"
              :disabled="activeTask?.status === 'COMMUNICATING'"
              @click="handleApprove"
            >
              同意提交
            </JpmButton>
          </div>
        </div>
      </template>
    </JpmModal>

    <!-- 待反馈提交弹窗 -->
    <JpmModal v-model:show="replyVisible" preset="card" title="提交跨部门沟通反馈" class="w-560px">
      <div v-if="activeCoord" class="flex flex-col gap-12px">
        <JpmDescriptions :column="1" bordered size="small">
          <JpmDescriptionsItem label="关联事项">{{ activeCoord.title }}（{{ activeCoord.bizNo }}）</JpmDescriptionsItem>
          <JpmDescriptionsItem label="发起征询人">{{ activeCoord.requesterName }}</JpmDescriptionsItem>
          <JpmDescriptionsItem label="受询处室">{{ getRoleLabel(activeCoord.targetRole) }}</JpmDescriptionsItem>
          <JpmDescriptionsItem label="征询说明">{{ activeCoord.requestComment }}</JpmDescriptionsItem>
        </JpmDescriptions>
        <JpmForm label-placement="top">
          <JpmFormItem label="反馈意见">
            <JpmInput
              v-model:value="replyComment"
              type="textarea"
              :rows="4"
              placeholder="请输入本处室核查与反馈意见，提交后主办理任务将自动解除挂起"
            />
          </JpmFormItem>
        </JpmForm>
      </div>
      <template #footer>
        <div class="flex justify-end gap-8px">
          <JpmButton @click="replyVisible = false">取消</JpmButton>
          <JpmButton type="primary" :loading="replySubmitting" @click="handleReplySubmit">提交反馈</JpmButton>
        </div>
      </template>
    </JpmModal>

    <!-- 会签进度抽屉 -->
    <JpmDrawer v-model:show="progressVisible" :width="780">
      <JpmDrawerContent title="会签审批进度详情" closable>
        <JpmSpin :show="detailLoading">
          <WorkflowProgressBar :detail="activeDetail" />
          <div v-if="activeDetail" class="mt-16px flex justify-end">
            <JpmButton type="primary" size="small" @click="printVisible = true">
              <template #icon><SvgIcon icon="mdi:printer" /></template>
              预览并打印会签单
            </JpmButton>
          </div>
        </JpmSpin>
      </JpmDrawerContent>
    </JpmDrawer>

    <!-- 正式会签单打印弹窗 -->
    <CountersignPrintModal v-model:show="printVisible" :detail="activeDetail" />
  </JpmCard>
</template>

<style scoped>
.role-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  background: #f4f8ff;
  border: 1px solid #dbeafe;
  border-radius: 6px;
  padding: 10px 14px;
  margin-bottom: 14px;
}
.role-banner-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
}
.role-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #2563eb;
}
.role-tip {
  font-size: 12.5px;
  color: #4b5563;
}
.filter-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 18px;
  margin-bottom: 12px;
}
.filter-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 260px;
}
.filter-label {
  font-size: 13px;
  color: #333;
  white-space: nowrap;
}
.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.section-subtitle {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
}
.biz-fields-box {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 12px 14px 4px;
}
.opinion-box {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 12px 14px 4px;
}
.coord-inline-box {
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 6px;
  padding: 12px 14px;
}
:deep(.n-data-table .n-data-table-th) {
  background-color: #f7f8fa;
  color: #333;
  font-weight: 600;
}
</style>

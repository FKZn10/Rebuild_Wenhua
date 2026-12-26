<script setup lang="ts">
import { computed } from 'vue';
import type { WfInstanceDetailVO, WfTaskVO } from '@/service/api/campus';
import { formatDateTime, formatYuan } from '@/utils/common';

const props = defineProps<{
  detail: WfInstanceDetailVO | null;
}>();

const ROLE_LABELS: Record<string, string> = {
  ADMIN: '基建与后勤处',
  OPERATOR: '经办人（基建科）',
  AUDIT: '审计法务处',
  FINANCE: '计划财务处',
  LEADER: '分管校领导'
};

const BIZ_TYPE_LABELS: Record<string, string> = {
  CONTRACT_SIGN: '合同会签',
  CONTRACT_CHANGE: '变更签证',
  PAYMENT_APPLY: '工程款支付',
  SITE_ENTRY: '施工入校审批',
  SITE_PERMIT: '开工与作业许可',
  COMPLETION_ACCEPTANCE: '竣工联合验收',
  PROJECT_SETTLEMENT: '竣工结算审定'
};

const MODE_LABELS: Record<string, string> = {
  SERIAL: '串行审批',
  PARALLEL_ALL: '并行会签',
  OR_ANY: '或签'
};

const INSTANCE_STATUS_MAP: Record<string, { label: string; color: string; bg: string }> = {
  RUNNING: { label: '会签审批中', color: '#2563eb', bg: '#eff6ff' },
  APPROVED: { label: '已审定通过', color: '#16a34a', bg: '#f0fdf4' },
  REJECTED: { label: '已驳回', color: '#dc2626', bg: '#fef2f2' },
  RETURNED: { label: '已退回', color: '#d97706', bg: '#fffbeb' },
  WITHDRAWN: { label: '已撤回', color: '#6b7280', bg: '#f3f4f6' },
  VOIDED: { label: '已作废', color: '#6b7280', bg: '#f3f4f6' }
};

const TASK_STATUS_MAP: Record<string, { label: string; color: string; symbol: string }> = {
  APPROVED: { label: '已通过', color: '#16a34a', symbol: '✓' },
  PENDING: { label: '待办理', color: '#2b85f5', symbol: '●' },
  COMMUNICATING: { label: '沟通中', color: '#d97706', symbol: '●' },
  REJECTED: { label: '已驳回', color: '#dc2626', symbol: '✕' },
  RETURNED: { label: '已退回', color: '#ea580c', symbol: '↩' },
  CANCELED: { label: '已取消', color: '#9ca3af', symbol: '—' }
};

const FIELD_LABELS: Record<string, string> = {
  assessedAmount: '投控测算金额',
  approvedAmount: '核定金额',
  deductReason: '核减理由',
  fundSource: '资金来源',
  prelimAmount: '初审造价',
  auditFeedback: '审计意见',
  retentionRate: '质保金比例',
  retentionDueDate: '质保金到期日',
  conclusion: '验收结论',
  rectifications: '整改项'
};

function getRoleLabel(role: string) {
  return ROLE_LABELS[role] || role;
}

function getBizTypeLabel(bizType: string) {
  return BIZ_TYPE_LABELS[bizType] || bizType;
}

function getModeLabel(mode: string) {
  return MODE_LABELS[mode] || mode;
}

function getInstanceStatus(status: string) {
  return INSTANCE_STATUS_MAP[status] || { label: status, color: '#606266', bg: '#f5f7fa' };
}

function getTaskStatus(status: string) {
  return TASK_STATUS_MAP[status] || { label: status, color: '#606266', symbol: '•' };
}

function parseFieldPayload(payload: string | null): { label: string; value: string }[] {
  if (!payload) return [];
  try {
    const obj = JSON.parse(payload);
    if (!obj || typeof obj !== 'object') return [];
    return Object.entries(obj)
      .filter(([, v]) => v !== null && v !== undefined && v !== '')
      .map(([k, v]) => {
        let displayVal = String(v);
        if (k === 'fundSource') {
          displayVal = v === 'FISCAL' ? '财政资金' : v === 'SELF_FUNDED' ? '学校自筹' : String(v);
        } else if (k === 'conclusion') {
          displayVal = v === 'PASS' ? '验收通过' : v === 'RECTIFY' ? '限期整改' : String(v);
        } else if (k === 'retentionRate') {
          displayVal = `${v}%`;
        } else if (['assessedAmount', 'approvedAmount', 'prelimAmount'].includes(k) && !Number.isNaN(Number(v))) {
          displayVal = `¥${formatYuan(Number(v))}`;
        }
        return {
          label: FIELD_LABELS[k] || k,
          value: displayVal
        };
      });
  } catch {
    return [];
  }
}

interface StepGroup {
  stepOrder: number;
  nodeName: string;
  approvalMode: string;
  isCurrent: boolean;
  isFinished: boolean;
  tasks: WfTaskVO[];
  plannedRoles: string[];
}

const stepGroups = computed<StepGroup[]>(() => {
  if (!props.detail) return [];
  const { instance, nodes, tasks } = props.detail;
  const sortedNodes = [...(nodes || [])].sort((a, b) => a.stepOrder - b.stepOrder);

  return sortedNodes.map(node => {
    const nodeTasks = (tasks || []).filter(t => t.stepOrder === node.stepOrder);
    const roles = (node.assigneeRoles || '')
      .split(',')
      .map(r => r.trim())
      .filter(Boolean);
    const isCurrent = instance.status === 'RUNNING' && instance.currentStep === node.stepOrder;
    const isFinished =
      nodeTasks.length > 0 &&
      nodeTasks.every(t => t.status === 'APPROVED' || t.status === 'CANCELED') &&
      nodeTasks.some(t => t.status === 'APPROVED');

    return {
      stepOrder: node.stepOrder,
      nodeName: node.nodeName,
      approvalMode: node.approvalMode,
      isCurrent,
      isFinished,
      tasks: nodeTasks,
      plannedRoles: roles
    };
  });
});

const instanceStatusInfo = computed(() =>
  props.detail ? getInstanceStatus(props.detail.instance.status) : { label: '-', color: '#606266', bg: '#f5f7fa' }
);
</script>

<template>
  <div v-if="detail" class="wf-progress-wrap">
    <!-- 顶部流程摘要 -->
    <div class="wf-summary-bar">
      <div class="wf-summary-top">
        <div class="wf-summary-title">
          <span class="wf-biz-badge">{{ getBizTypeLabel(detail.instance.bizType) }}</span>
          <span class="wf-title-text">{{ detail.instance.title }}</span>
        </div>
        <span
          class="wf-status-pill"
          :style="{ color: instanceStatusInfo.color, backgroundColor: instanceStatusInfo.bg, borderColor: instanceStatusInfo.color + '33' }"
        >
          {{ instanceStatusInfo.label }}
        </span>
      </div>
      <div class="wf-summary-meta">
        <span>流程编号：<strong>{{ detail.instance.instanceNo }}</strong></span>
        <span>业务单号：<strong>{{ detail.instance.bizNo }}</strong></span>
        <span v-if="detail.instance.amount > 0">
          涉及金额：<strong class="text-#c4563d">¥{{ formatYuan(detail.instance.amount) }}</strong>
        </span>
        <span>发起人：<strong>{{ detail.instance.initiatorName }}</strong></span>
        <span>发起时间：{{ formatDateTime(detail.instance.createdAt) }}</span>
      </div>
    </div>

    <!-- 节点步骤流 -->
    <div class="wf-steps-scroll">
      <div class="wf-steps-row">
        <template v-for="(step, idx) in stepGroups" :key="step.stepOrder">
          <div
            class="wf-step-card"
            :class="{
              'is-current': step.isCurrent,
              'is-finished': step.isFinished
            }"
          >
            <div class="wf-step-head">
              <div class="wf-step-name">
                <span class="wf-step-index">{{ step.stepOrder }}</span>
                <span>{{ step.nodeName }}</span>
              </div>
              <span class="wf-mode-tag">{{ getModeLabel(step.approvalMode) }}</span>
            </div>

            <div class="wf-step-body">
              <template v-if="step.tasks.length > 0">
                <div v-for="task in step.tasks" :key="task.id" class="wf-task-item">
                  <div class="wf-task-row">
                    <span class="wf-role-name">{{ getRoleLabel(task.assigneeRole) }}</span>
                    <span class="wf-task-status" :style="{ color: getTaskStatus(task.status).color }">
                      <span class="wf-status-symbol">{{ getTaskStatus(task.status).symbol }}</span>
                      {{ getTaskStatus(task.status).label }}
                    </span>
                  </div>
                  <div v-if="task.assigneeName" class="wf-task-person">
                    办理人：{{ task.assigneeName }}
                    <span v-if="task.handledAt" class="wf-task-time">· {{ formatDateTime(task.handledAt, 'MM-DD HH:mm') }}</span>
                  </div>
                  <div v-if="parseFieldPayload(task.fieldPayload).length > 0" class="wf-field-tags">
                    <span v-for="f in parseFieldPayload(task.fieldPayload)" :key="f.label" class="wf-field-chip">
                      {{ f.label }}：{{ f.value }}
                    </span>
                  </div>
                  <div v-if="task.actionComment" class="wf-task-comment">
                    “{{ task.actionComment }}”
                  </div>
                </div>
              </template>
              <template v-else>
                <div v-for="role in step.plannedRoles" :key="role" class="wf-task-item is-upcoming">
                  <div class="wf-task-row">
                    <span class="wf-role-name">{{ getRoleLabel(role) }}</span>
                    <span class="wf-upcoming-text">待到达</span>
                  </div>
                </div>
              </template>
            </div>
          </div>

          <div v-if="idx < stepGroups.length - 1" class="wf-step-arrow">→</div>
        </template>
      </div>
    </div>

    <!-- 沟通协办记录 -->
    <div v-if="detail.coordinations && detail.coordinations.length > 0" class="wf-extra-section">
      <div class="wf-extra-title">沟通协办记录（{{ detail.coordinations.length }}）</div>
      <div class="wf-coord-list">
        <div v-for="coord in detail.coordinations" :key="coord.id" class="wf-coord-item">
          <div class="wf-coord-head">
            <span>
              <strong>{{ coord.requesterName }}</strong> 征询
              <strong>{{ getRoleLabel(coord.targetRole) }}</strong>
              <span v-if="coord.targetName">（{{ coord.targetName }}）</span>
            </span>
            <span
              class="wf-coord-status"
              :style="{ color: coord.status === 'REPLIED' ? '#16a34a' : '#d97706' }"
            >
              {{ coord.status === 'REPLIED' ? '已反馈' : coord.status === 'PENDING' ? '待反馈' : '已取消' }}
            </span>
          </div>
          <div class="wf-coord-text">征询说明：{{ coord.requestComment }}</div>
          <div v-if="coord.feedbackComment" class="wf-coord-reply">
            反馈意见：{{ coord.feedbackComment }}
            <span class="wf-task-time">（{{ formatDateTime(coord.repliedAt, 'MM-DD HH:mm') }}）</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 抄送人员 -->
    <div v-if="detail.ccs && detail.ccs.length > 0" class="wf-extra-section">
      <div class="wf-extra-title">抄送处室（{{ detail.ccs.length }}）</div>
      <div class="wf-cc-list">
        <span v-for="cc in detail.ccs" :key="cc.id" class="wf-cc-chip">
          {{ getRoleLabel(cc.receiverRole) }}
          <span v-if="cc.receiverName">（{{ cc.receiverName }}）</span>
          <span :style="{ color: cc.readFlag ? '#16a34a' : '#909399', marginLeft: '4px' }">
            {{ cc.readFlag ? '已阅' : '未阅' }}
          </span>
        </span>
      </div>
    </div>
  </div>
  <JpmEmpty v-else description="暂无会签流程数据" />
</template>

<style scoped>
.wf-progress-wrap {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.wf-summary-bar {
  background: #f8fafc;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 12px 14px;
}
.wf-summary-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}
.wf-summary-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.wf-biz-badge {
  font-size: 12px;
  color: #1d4ed8;
  background: #dbeafe;
  padding: 2px 8px;
  border-radius: 4px;
  white-space: nowrap;
}
.wf-title-text {
  font-size: 14px;
  font-weight: 600;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wf-status-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 10px;
  border-radius: 12px;
  border: 1px solid transparent;
  white-space: nowrap;
}
.wf-summary-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
  font-size: 12.5px;
  color: #606266;
}
.wf-summary-meta strong {
  color: #303133;
  font-weight: 600;
}
.wf-steps-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}
.wf-steps-row {
  display: flex;
  align-items: stretch;
  gap: 8px;
  min-width: max-content;
}
.wf-step-card {
  width: 228px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.wf-step-card.is-current {
  border-color: #2b85f5;
  box-shadow: 0 0 0 2px rgba(43, 133, 245, 0.12);
}
.wf-step-card.is-finished {
  border-color: #bbf7d0;
  background: #fcfffd;
}
.wf-step-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding-bottom: 6px;
  border-bottom: 1px dashed #ebeef5;
}
.wf-step-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}
.wf-step-index {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: #2b85f5;
  color: #fff;
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.wf-step-card.is-finished .wf-step-index {
  background: #16a34a;
}
.wf-mode-tag {
  font-size: 11px;
  color: #606266;
  background: #f3f4f6;
  padding: 1px 6px;
  border-radius: 3px;
  white-space: nowrap;
}
.wf-step-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.wf-task-item {
  background: #fafafa;
  border: 1px solid #f0f2f5;
  border-radius: 4px;
  padding: 7px 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.wf-task-item.is-upcoming {
  opacity: 0.72;
}
.wf-task-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.wf-role-name {
  font-size: 12.5px;
  font-weight: 600;
  color: #303133;
}
.wf-task-status {
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  white-space: nowrap;
}
.wf-status-symbol {
  font-size: 11px;
}
.wf-upcoming-text {
  font-size: 12px;
  color: #9ca3af;
}
.wf-task-person {
  font-size: 11.5px;
  color: #606266;
}
.wf-task-time {
  color: #909399;
}
.wf-field-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.wf-field-chip {
  font-size: 11px;
  color: #1e40af;
  background: #eff6ff;
  border: 1px solid #dbeafe;
  padding: 1px 5px;
  border-radius: 3px;
}
.wf-task-comment {
  font-size: 12px;
  color: #4b5563;
  background: #fff;
  border-left: 2px solid #cbd5e1;
  padding: 3px 6px;
  line-height: 1.45;
  word-break: break-word;
}
.wf-step-arrow {
  display: flex;
  align-items: center;
  color: #9ca3af;
  font-size: 16px;
  font-weight: 600;
  padding: 0 2px;
}
.wf-extra-section {
  border-top: 1px solid #ebeef5;
  padding-top: 10px;
}
.wf-extra-title {
  font-size: 12.5px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 6px;
}
.wf-coord-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.wf-coord-item {
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 4px;
  padding: 8px 10px;
  font-size: 12px;
  color: #374151;
}
.wf-coord-head {
  display: flex;
  justify-content: space-between;
  margin-bottom: 4px;
}
.wf-coord-status {
  font-weight: 600;
}
.wf-coord-text {
  color: #4b5563;
}
.wf-coord-reply {
  margin-top: 4px;
  color: #166534;
}
.wf-cc-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.wf-cc-chip {
  font-size: 12px;
  color: #374151;
  background: #f3f4f6;
  border: 1px solid #e5e7eb;
  padding: 2px 8px;
  border-radius: 4px;
}
</style>

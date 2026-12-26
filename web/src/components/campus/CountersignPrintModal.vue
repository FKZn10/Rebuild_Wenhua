<script setup lang="ts">
import { computed, ref } from 'vue';
import dayjs from 'dayjs';
import type { WfInstanceDetailVO } from '@/service/api/campus';
import { $jpm } from '@/components/jpmUi';
import { formatDateTime, formatYuan } from '@/utils/common';

const props = defineProps<{
  show: boolean;
  detail: WfInstanceDetailVO | null;
}>();

const emit = defineEmits<{
  (e: 'update:show', value: boolean): void;
}>();

const printAreaRef = ref<HTMLElement | null>(null);

const visible = computed({
  get: () => props.show,
  set: val => emit('update:show', val)
});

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

const INSTANCE_STATUS_LABELS: Record<string, string> = {
  RUNNING: '会签审批中',
  APPROVED: '已审定通过',
  REJECTED: '已驳回',
  RETURNED: '已退回修改',
  WITHDRAWN: '已撤回',
  VOIDED: '已作废'
};

const TASK_STATUS_LABELS: Record<string, string> = {
  APPROVED: '同意',
  PENDING: '待签批',
  COMMUNICATING: '沟通协办中',
  REJECTED: '驳回',
  RETURNED: '退回',
  CANCELED: '已取消'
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

function formatFieldSummary(payload: string | null): string {
  if (!payload) return '';
  try {
    const obj = JSON.parse(payload);
    if (!obj || typeof obj !== 'object') return '';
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
        return `${FIELD_LABELS[k] || k}：${displayVal}`;
      })
      .join('；');
  } catch {
    return '';
  }
}

interface SignRow {
  stepOrder: number;
  nodeName: string;
  deptName: string;
  statusText: string;
  commentText: string;
  fieldText: string;
  signerText: string;
}

const signRows = computed<SignRow[]>(() => {
  if (!props.detail) return [];
  const { nodes, tasks } = props.detail;
  const sortedNodes = [...(nodes || [])].sort((a, b) => a.stepOrder - b.stepOrder);
  const rows: SignRow[] = [];

  for (const node of sortedNodes) {
    const nodeTasks = (tasks || []).filter(t => t.stepOrder === node.stepOrder && t.status !== 'CANCELED');
    if (nodeTasks.length > 0) {
      for (const task of nodeTasks) {
        rows.push({
          stepOrder: node.stepOrder,
          nodeName: node.nodeName,
          deptName: getRoleLabel(task.assigneeRole),
          statusText: TASK_STATUS_LABELS[task.status] || task.status,
          commentText: task.actionComment || (task.status === 'PENDING' ? '（待签批）' : '无附加意见'),
          fieldText: formatFieldSummary(task.fieldPayload),
          signerText: task.assigneeName
            ? `${task.assigneeName}${task.handledAt ? ` / ${formatDateTime(task.handledAt, 'YYYY-MM-DD HH:mm')}` : ''}`
            : '待签收'
        });
      }
    } else {
      const roles = (node.assigneeRoles || '')
        .split(',')
        .map(r => r.trim())
        .filter(Boolean);
      for (const role of roles) {
        rows.push({
          stepOrder: node.stepOrder,
          nodeName: node.nodeName,
          deptName: getRoleLabel(role),
          statusText: '未到达',
          commentText: '—',
          fieldText: '',
          signerText: '—'
        });
      }
    }
  }
  return rows;
});

const printDateStr = computed(() => dayjs().format('YYYY年MM月DD日'));

function handlePrint() {
  if (!printAreaRef.value) return;
  const htmlContent = printAreaRef.value.innerHTML;
  const printWin = window.open('', '_blank', 'width=920,height=1040');
  if (!printWin) {
    $jpm.$message.warning('浏览器拦截了打印窗口，请允许弹窗后重试');
    return;
  }
  printWin.document.open();
  printWin.document.write(`<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <title>文华学院设施升级工程审批会签单 - ${props.detail?.instance.bizNo || ''}</title>
  <style>
    @page { size: A4; margin: 14mm 14mm; }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      padding: 0;
      font-family: "SimSun", "Songti SC", "Microsoft YaHei", serif;
      color: #1f2937;
      background: #fff;
      -webkit-print-color-adjust: exact;
      print-color-adjust: exact;
    }
    .sheet-paper { padding: 4px 8px; }
    .red-header {
      text-align: center;
      color: #b91c1c;
      font-size: 24px;
      font-weight: 700;
      letter-spacing: 3px;
      margin-bottom: 6px;
    }
    .red-subtitle {
      text-align: center;
      color: #991b1b;
      font-size: 13px;
      margin-bottom: 10px;
    }
    .red-double-line {
      border-top: 2px solid #b91c1c;
      border-bottom: 1px solid #b91c1c;
      height: 4px;
      margin-bottom: 12px;
    }
    .sheet-meta {
      display: flex;
      justify-content: space-between;
      font-size: 12.5px;
      margin-bottom: 10px;
      color: #374151;
    }
    .sheet-table {
      width: 100%;
      border-collapse: collapse;
      margin-bottom: 14px;
      font-size: 13px;
    }
    .sheet-table th,
    .sheet-table td {
      border: 1px solid #374151;
      padding: 8px 10px;
      line-height: 1.55;
      vertical-align: middle;
    }
    .sheet-table th {
      background: #f9fafb;
      font-weight: 700;
      text-align: center;
      color: #111827;
    }
    .sheet-section-title {
      font-size: 14px;
      font-weight: 700;
      color: #111827;
      margin: 10px 0 6px;
    }
    .field-note {
      font-size: 12px;
      color: #1e40af;
      margin-top: 3px;
    }
    .conclusion-box {
      border: 1px solid #374151;
      padding: 10px 12px;
      font-size: 13px;
      line-height: 1.7;
    }
    .sheet-footer {
      display: flex;
      justify-content: space-between;
      margin-top: 14px;
      font-size: 12px;
      color: #4b5563;
    }
  </style>
</head>
<body>
  ${htmlContent}
</body>
</html>`);
  printWin.document.close();
  printWin.focus();
  setTimeout(() => {
    printWin.print();
  }, 260);
}
</script>

<template>
  <JpmModal v-model:show="visible" preset="card" title="正式会签单预览与打印" class="w-860px max-w-95vw">
    <div v-if="detail" ref="printAreaRef" class="sheet-paper">
      <div class="red-header">文华学院设施升级工程审批会签单</div>
      <div class="red-subtitle">文华学院基建与后勤处 · 工程项目全过程内控会签归档表</div>
      <div class="red-double-line" />

      <div class="sheet-meta">
        <span>业务单据编号：<strong>{{ detail.instance.bizNo }}</strong></span>
        <span>会签流程号：<strong>{{ detail.instance.instanceNo }}</strong></span>
        <span>打印日期：{{ printDateStr }}</span>
      </div>

      <table class="sheet-table">
        <tbody>
          <tr>
            <th style="width: 15%">事项标题</th>
            <td colspan="3"><strong>{{ detail.instance.title }}</strong></td>
          </tr>
          <tr>
            <th style="width: 15%">业务类别</th>
            <td style="width: 35%">{{ getBizTypeLabel(detail.instance.bizType) }}</td>
            <th style="width: 15%">涉及金额</th>
            <td style="width: 35%">
              <strong v-if="detail.instance.amount > 0">¥{{ formatYuan(detail.instance.amount) }} 元</strong>
              <span v-else>不涉及直接资金拨付</span>
            </td>
          </tr>
          <tr>
            <th>发起部门与经办</th>
            <td>{{ detail.instance.initiatorName }}</td>
            <th>发起时间</th>
            <td>{{ formatDateTime(detail.instance.createdAt) }}</td>
          </tr>
        </tbody>
      </table>

      <div class="sheet-section-title">一、各处室会签审批意见</div>
      <table class="sheet-table">
        <thead>
          <tr>
            <th style="width: 16%">审批环节</th>
            <th style="width: 17%">会签处室</th>
            <th style="width: 11%">签批结果</th>
            <th style="width: 36%">审批意见与核定说明</th>
            <th style="width: 20%">签批人 / 时间</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, idx) in signRows" :key="idx">
            <td style="text-align: center">第{{ row.stepOrder }}步 · {{ row.nodeName }}</td>
            <td style="text-align: center">{{ row.deptName }}</td>
            <td style="text-align: center; font-weight: 600">{{ row.statusText }}</td>
            <td>
              <div>{{ row.commentText }}</div>
              <div v-if="row.fieldText" class="field-note">{{ row.fieldText }}</div>
            </td>
            <td style="text-align: center; font-size: 12px">{{ row.signerText }}</td>
          </tr>
        </tbody>
      </table>

      <template v-if="detail.coordinations && detail.coordinations.length > 0">
        <div class="sheet-section-title">二、跨部门沟通协办记录</div>
        <table class="sheet-table">
          <thead>
            <tr>
              <th style="width: 18%">发起征询人</th>
              <th style="width: 16%">受询处室</th>
              <th style="width: 30%">征询说明</th>
              <th style="width: 36%">反馈意见与时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="coord in detail.coordinations" :key="coord.id">
              <td style="text-align: center">{{ coord.requesterName }}</td>
              <td style="text-align: center">{{ getRoleLabel(coord.targetRole) }}</td>
              <td>{{ coord.requestComment }}</td>
              <td>
                <span v-if="coord.feedbackComment">
                  {{ coord.feedbackComment }}（{{ formatDateTime(coord.repliedAt, 'YYYY-MM-DD HH:mm') }}）
                </span>
                <span v-else>待反馈</span>
              </td>
            </tr>
          </tbody>
        </table>
      </template>

      <div class="sheet-section-title">
        {{ detail.coordinations && detail.coordinations.length > 0 ? '三' : '二' }}、审定结论与归档
      </div>
      <div class="conclusion-box">
        <div>
          <strong>审定结论：</strong>
          <span>{{ INSTANCE_STATUS_LABELS[detail.instance.status] || detail.instance.status }}</span>
          <span v-if="detail.instance.finishedAt" style="margin-left: 16px">
            办结时间：{{ formatDateTime(detail.instance.finishedAt) }}
          </span>
        </div>
        <div v-if="detail.ccs && detail.ccs.length > 0">
          <strong>抄送处室：</strong>
          {{ detail.ccs.map(c => getRoleLabel(c.receiverRole)).join('、') }}
        </div>
        <div>
          <strong>归档说明：</strong>本会签单由文华学院设施升级管理系统自动生成，经各职能处室电子签批后与纸质附件一并归档备查。
        </div>
      </div>

      <div class="sheet-footer">
        <span>制单单位：文华学院基建与后勤处</span>
        <span>打印日期：{{ printDateStr }}</span>
      </div>
    </div>
    <JpmEmpty v-else description="暂无可打印的会签单数据" />

    <template #footer>
      <div class="flex justify-end gap-8px">
        <JpmButton @click="visible = false">关闭</JpmButton>
        <JpmButton type="primary" :disabled="!detail" @click="handlePrint">
          <template #icon><SvgIcon icon="mdi:printer" /></template>
          打印 / 导出 PDF
        </JpmButton>
      </div>
    </template>
  </JpmModal>
</template>

<style scoped>
.sheet-paper {
  background: #fff;
  padding: 12px 16px;
  font-family: 'SimSun', 'Songti SC', 'Microsoft YaHei', serif;
  color: #1f2937;
  border: 1px solid #e5e7eb;
  border-radius: 4px;
}
.red-header {
  text-align: center;
  color: #b91c1c;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 3px;
  margin-bottom: 4px;
}
.red-subtitle {
  text-align: center;
  color: #991b1b;
  font-size: 12.5px;
  margin-bottom: 10px;
}
.red-double-line {
  border-top: 2px solid #b91c1c;
  border-bottom: 1px solid #b91c1c;
  height: 4px;
  margin-bottom: 12px;
}
.sheet-meta {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12.5px;
  margin-bottom: 10px;
  color: #374151;
}
.sheet-table {
  width: 100%;
  border-collapse: collapse;
  margin-bottom: 12px;
  font-size: 12.5px;
}
.sheet-table th,
.sheet-table td {
  border: 1px solid #374151;
  padding: 7px 9px;
  line-height: 1.5;
  vertical-align: middle;
}
.sheet-table th {
  background: #f9fafb;
  font-weight: 700;
  text-align: center;
  color: #111827;
}
.sheet-section-title {
  font-size: 13.5px;
  font-weight: 700;
  color: #111827;
  margin: 10px 0 6px;
}
.field-note {
  font-size: 11.5px;
  color: #1e40af;
  margin-top: 3px;
}
.conclusion-box {
  border: 1px solid #374151;
  padding: 9px 12px;
  font-size: 12.5px;
  line-height: 1.7;
}
.sheet-footer {
  display: flex;
  justify-content: space-between;
  margin-top: 12px;
  font-size: 12px;
  color: #4b5563;
}
</style>

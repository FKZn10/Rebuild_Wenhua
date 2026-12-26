<script lang="ts" setup>
import { computed, onMounted, reactive, ref } from 'vue';
import type { PaginationProps } from 'naive-ui';
import { useDraggableColumns } from '@/hooks/common/useDraggableColumns';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useProjectStore } from '@/store/modules/project';
import { dispatchOutboxApi, reconcileLedgersApi, type OutboxEventVO } from '@/service/api/fundGuard';
import { $jpm } from '@/components/jpmUi';
import { exportRowsToCsv, formatYuan, renderUserAvatarCell } from '@/utils/common';
import type { DemoFundLedger } from '@/mock/fundGuardData';

defineOptions({ name: 'ledger' });

const fgStore = useFundGuardStore();
const projectStore = useProjectStore();

const activeTab = ref<'ledger' | 'outbox'>('ledger');
const search = reactive({ contractNo: '', bizType: null as string | null });

const rows = computed(() =>
  [...fgStore.ledgers]
    .reverse()
    .filter(item => {
      if (projectStore.currentProjectId && item.projectId !== projectStore.currentProjectId) return false;
      if (search.contractNo && !item.contractNo.toLowerCase().includes(search.contractNo.trim().toLowerCase())) {
        return false;
      }
      if (search.bizType && item.bizType !== search.bizType) return false;
      return true;
    })
);

const pagination = reactive<PaginationProps>({
  page: 1,
  pageSize: 10,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  prefix: info => `共有 ${info.itemCount} 条数据`
});

async function handleReconcile() {
  if (!fgStore.backendOnline) {
    $jpm.$message.warning('未连接资金服务，无法执行对账');
    return;
  }
  try {
    const res = await reconcileLedgersApi();
    fgStore.reconcileInfo = res;
    if (res.consistent) {
      $jpm.$message.success(`全库对账通过：共核验 ${res.checkedContracts} 份合同、${res.totalLedgers} 笔流水，0 误差`);
    } else {
      $jpm.$message.error(`发现差异：${res.issues.join('；')}`);
    }
  } catch (e: any) {
    $jpm.$message.error(e?.message || '对账失败');
  }
}

async function handleDispatchOutbox() {
  if (!fgStore.backendOnline) {
    $jpm.$message.info('未连接资金服务，无法补发通知');
    return;
  }
  try {
    const res = await dispatchOutboxApi();
    await fgStore.syncFromBackend();
    $jpm.$message.success(`投递完成：扫描 ${res.scanned} 条，成功 ${res.sent} 条，重试 ${res.retried} 条，死信 ${res.dead} 条`);
  } catch (e: any) {
    $jpm.$message.error(e?.message || '触发投递失败');
  }
}

function handleExport() {
  exportRowsToCsv(
    '资金流水台账',
    ['流水编号', '合同编号', '业务单号', '业务动作', '发生额(元)', '冻结后(元)', '实付后(元)', '可用后(元)', '经办人', '记账时间'],
    rows.value.map(r => [r.ledgerNo, r.contractNo, r.bizNo, BIZ_LABEL[r.bizType] || r.bizType, r.deltaAmount, r.afterFrozen, r.afterPaid, r.afterAvailable, r.operator, r.createdAt])
  );
}

const BIZ_LABEL: Record<string, string> = {
  CONTRACT_SIGN: '合同签约',
  CHANGE_APPROVE: '变更生效',
  PAY_FREEZE: '付款冻结',
  PAY_APPROVE: '审批通过',
  PAY_UNFREEZE: '驳回解冻',
  PAY_SETTLE: '冻结转实付'
};

const columns = useDraggableColumns<DemoFundLedger>('ledger_fund', [
  { title: '序号', key: 'idx', width: 60, align: 'center', render: (_r, i) => i + 1 },
  { title: '流水编号', key: 'ledgerNo', width: 120, align: 'center' },
  { title: '合同编号', key: 'contractNo', width: 120, align: 'center' },
  { title: '业务单号', key: 'bizNo', width: 120, align: 'center' },
  { title: '业务动作', key: 'bizType', width: 100, align: 'center', render: r => BIZ_LABEL[r.bizType] || r.bizType },
  { title: '发生额(元)', key: 'deltaAmount', width: 125, align: 'right', render: r => formatYuan(r.deltaAmount) },
  { title: '冻结变动(元)', key: 'frozenFlow', width: 185, align: 'right', render: r => `${formatYuan(r.beforeFrozen)} → ${formatYuan(r.afterFrozen)}` },
  { title: '实付变动(元)', key: 'paidFlow', width: 185, align: 'right', render: r => `${formatYuan(r.beforePaid)} → ${formatYuan(r.afterPaid)}` },
  { title: '可用变动(元)', key: 'availFlow', width: 195, align: 'right', render: r => `${formatYuan(r.beforeAvailable)} → ${formatYuan(r.afterAvailable)}` },
  { title: '经办人', key: 'operator', width: 108, align: 'center', render: r => renderUserAvatarCell(r.operator) },
  { title: '记账时间', key: 'createdAt', width: 155, align: 'center' }
]);

const EVENT_TYPE_LABEL: Record<string, string> = {
  PAYMENT_SUBMITTED: '付款申请提交',
  PAYMENT_APPROVED: '付款审批通过',
  PAYMENT_REJECTED: '付款审批驳回',
  PAYMENT_PAID: '财务拨付完成'
};

const OUTBOX_STATUS_LABEL: Record<string, string> = {
  NEW: '待发送',
  SENT: '已发送',
  RETRY: '重试中',
  DEAD: '发送失败'
};

const outboxColumns = useDraggableColumns<OutboxEventVO>('ledger_outbox', [
  { title: '序号', key: 'idx', width: 60, align: 'center', render: (_r, i) => i + 1 },
  { title: '通知编号', key: 'eventId', width: 200 },
  { title: '业务通知类型', key: 'eventType', width: 140, align: 'center', render: r => EVENT_TYPE_LABEL[r.eventType] || r.eventType },
  { title: '发送状态', key: 'status', width: 90, align: 'center', render: r => OUTBOX_STATUS_LABEL[r.status] || r.status },
  { title: '重试次数', key: 'retryCount', width: 88, align: 'center' },
  { title: '通知摘要', key: 'payload', minWidth: 260, ellipsis: { tooltip: true } },
  { title: '创建时间', key: 'createdAt', width: 155, align: 'center' },
  { title: '发送时间', key: 'sentAt', width: 155, align: 'center', render: r => r.sentAt || '-' }
]);

onMounted(() => {
  void fgStore.syncFromBackend();
});
</script>

<template>
  <JpmCard :bordered="false" class="min-h-full">
    <JpmTabs v-model:value="activeTab" type="line" size="small" class="mb-12px">
      <JpmTabPane name="ledger" tab="资金流水台账" />
      <JpmTabPane name="outbox" tab="业务通知记录" />
    </JpmTabs>

    <template v-if="activeTab === 'ledger'">
      <div class="filter-row">
        <div class="filter-item">
          <span class="filter-label">合同编号：</span>
          <JpmInput v-model:value="search.contractNo" placeholder="请输入" clearable />
        </div>
        <div class="filter-item">
          <span class="filter-label">业务动作：</span>
          <JpmSelect
            v-model:value="search.bizType"
            :options="Object.entries(BIZ_LABEL).map(([value, label]) => ({ label, value }))"
            placeholder="请选择"
            clearable
            class="flex-1"
          />
        </div>
      </div>

      <div class="toolbar-row">
        <JpmButton type="primary" size="small" @click="fgStore.syncFromBackend()">
          <template #icon><SvgIcon icon="mdi:magnify" /></template>
          查询
        </JpmButton>
        <JpmButton
          size="small"
          @click="
            search.contractNo = '';
            search.bizType = null;
          "
        >
          重置
        </JpmButton>
        <JpmButton type="primary" size="small" @click="handleReconcile">执行全库对账</JpmButton>
        <JpmButton size="small" @click="handleExport">
          <template #icon><SvgIcon icon="mdi:download" /></template>
          导出
        </JpmButton>
      </div>

      <NDataTable
        :columns="columns"
        :data="rows"
        :pagination="pagination"
        :bordered="true"
        :single-line="false"
        size="medium"
        :scroll-x="1560"
      />
    </template>

    <template v-else>
      <div class="toolbar-row justify-between">
        <div class="flex items-center gap-16px text-13px text-#4b5563">
          <span>缓存服务：<strong>{{ fgStore.infraStatus.redisEnabled ? '已连接（Redis）' : '本地内存模式' }}</strong></span>
          <span>消息通道：<strong>{{ fgStore.infraStatus.mqEnabled ? '已连接（消息队列）' : '本地直连模式' }}</strong></span>
          <span>待发送：<strong>{{ fgStore.infraStatus.pendingOutboxCount }}</strong></span>
          <span>已发送：<strong>{{ fgStore.infraStatus.sentOutboxCount }}</strong></span>
          <span>失败：<strong>{{ fgStore.infraStatus.deadOutboxCount }}</strong></span>
        </div>
        <JpmButton type="primary" size="small" @click="handleDispatchOutbox">立即补发通知</JpmButton>
      </div>
      <NDataTable :columns="outboxColumns" :data="fgStore.outboxEvents" :bordered="true" :single-line="false" size="medium" :scroll-x="1260" />
    </template>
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

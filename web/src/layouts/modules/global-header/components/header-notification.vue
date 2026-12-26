<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { formatYuan } from '@/utils/common';

defineOptions({
  name: 'HeaderNotification'
});

interface Props {
  iconSize?: number;
}

const props = withDefaults(defineProps<Props>(), { iconSize: 1 });

const router = useRouter();
const fgStore = useFundGuardStore();
const showPopover = ref(false);

const pendingItems = computed(() =>
  fgStore.payments.filter(p => p.status === 'PENDING' || p.status === 'APPROVED')
);

const badgeValue = computed(() => {
  const n = pendingItems.value.length;
  return n > 0 ? String(n) : '';
});

function handleItemClick() {
  showPopover.value = false;
  router.push('/pay/contract-pay');
}

function handleViewAll() {
  showPopover.value = false;
  router.push('/pay/contract-pay');
}
</script>

<template>
  <JpmPopover
    v-model:show="showPopover"
    trigger="click"
    placement="bottom-end"
    :show-arrow="true"
    style="padding: 0"
  >
    <template #trigger>
      <JpmBadge :value="badgeValue" :show="Boolean(badgeValue)" :offset="[-2, 2]">
        <ButtonIcon icon="mdi:bell-outline" :icon-size="props.iconSize" tooltip-content="待办提醒" />
      </JpmBadge>
    </template>

    <div class="notif">
      <div class="notif__header">
        <span class="notif__title">待办审批 / 待付款</span>
        <span class="notif__count">共 {{ pendingItems.length }} 条</span>
      </div>

      <div class="notif__body">
        <template v-if="pendingItems.length">
          <div
            v-for="item in pendingItems"
            :key="item.id"
            class="notif-item"
            @click="handleItemClick"
          >
            <span class="notif-item__dot" :class="item.status === 'PENDING' ? 'bg-red-500' : 'bg-amber-500'" />
            <div class="notif-item__main">
              <div class="notif-item__title">{{ item.paymentNo }} · {{ item.title }}</div>
              <div class="notif-item__desc">
                {{ item.contractNo }} · ¥{{ formatYuan(item.applyAmount) }} ·
                {{ item.status === 'PENDING' ? '待审批' : '审批通过待财务支付' }}
              </div>
            </div>
            <div class="notif-item__time">{{ item.applyDate }}</div>
          </div>
        </template>
        <JpmEmpty v-else description="暂无待处理单据" class="py-24px" />
      </div>

      <div class="notif__footer" @click="handleViewAll">前往合同支付台账</div>
    </div>
  </JpmPopover>
</template>

<style scoped>
.notif {
  width: 360px;
  max-height: 440px;
  display: flex;
  flex-direction: column;
}
.notif__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #eee;
}
.notif__title {
  font-size: 14px;
  font-weight: 600;
}
.notif__count {
  font-size: 12px;
  color: #9ca3af;
}
.notif__body {
  flex: 1;
  overflow-y: auto;
  min-height: 80px;
}
.notif-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 16px;
  cursor: pointer;
  transition: background-color 0.15s ease;
}
.notif-item:hover {
  background-color: #f5f7fa;
}
.notif-item__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  margin-top: 7px;
  flex-shrink: 0;
}
.notif-item__main {
  flex: 1;
  min-width: 0;
}
.notif-item__title {
  font-size: 13px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notif-item__desc {
  font-size: 12px;
  color: #6b7280;
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notif-item__time {
  font-size: 11px;
  color: #9ca3af;
  flex-shrink: 0;
}
.notif__footer {
  padding: 10px 16px;
  text-align: center;
  font-size: 13px;
  color: #4b5563;
  border-top: 1px solid #eee;
  cursor: pointer;
}
.notif__footer:hover {
  background-color: #f5f7fa;
}
</style>

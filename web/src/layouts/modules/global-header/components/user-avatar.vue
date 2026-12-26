<script setup lang="ts">
import { computed } from 'vue';
import type { VNode } from 'vue';
import { type CampusRoleCode, DEMO_ROLES, useAuthStore } from '@/store/modules/auth';
import { useFundGuardStore } from '@/store/modules/fundGuard';
import { useRouterPush } from '@/hooks/common/router';
import { useSvgIcon } from '@/hooks/common/icon';
import { $t } from '@/locales';
import { $jpm } from '@/components/jpmUi';

defineOptions({
  name: 'UserAvatar'
});

const authStore = useAuthStore();
const fgStore = useFundGuardStore();
const { toLogin } = useRouterPush();
const { SvgIconVNode } = useSvgIcon();
const props = defineProps<{ iconSize?: number }>();

const iconSize = computed(() => props.iconSize || 1);

type DropdownKey = `role-${CampusRoleCode}` | 'refresh-backend' | 'logout';

type DropdownOption =
  | {
      key: DropdownKey;
      label: string;
      icon?: () => VNode;
    }
  | {
      type: 'divider';
      key: string;
    };

const options = computed<DropdownOption[]>(() => [
  ...DEMO_ROLES.map(r => ({
    key: `role-${r.code}` as DropdownKey,
    label: `${authStore.activeRoleCode === r.code ? '✓ ' : ''}切换角色：${r.label}`,
    icon: SvgIconVNode({ icon: 'mdi:account-switch-outline', fontSize: 17 })
  })),
  { type: 'divider', key: 'divider-0' },
  {
    label: '刷新业务数据',
    key: 'refresh-backend',
    icon: SvgIconVNode({ icon: 'mdi:refresh', fontSize: 17 })
  },
  { type: 'divider', key: 'divider-1' },
  {
    label: $t('common.logout'),
    key: 'logout',
    icon: SvgIconVNode({ icon: 'ph:sign-out', fontSize: 18 })
  }
]);

function logout() {
  window.$dialog?.info({
    title: $t('common.tip'),
    content: $t('common.logoutConfirm'),
    positiveText: $t('common.confirm'),
    negativeText: $t('common.cancel'),
    onPositiveClick: async () => {
      await authStore.resetStore();
      toLogin();
    }
  });
}

async function handleDropdown(key: DropdownKey) {
  if (key === 'logout') {
    logout();
    return;
  }
  if (key === 'refresh-backend') {
    const ok = await fgStore.syncFromBackend();
    if (ok) $jpm.$message.success('已同步最新后端数据');
    else $jpm.$message.warning('数据同步失败，请稍后重试');
    return;
  }
  if (key.startsWith('role-')) {
    const code = key.replace('role-', '') as CampusRoleCode;
    try {
      await authStore.switchDemoRole(code);
    } catch (err: any) {
      $jpm.$message.error(err?.message || '切换岗位失败');
      return;
    }
    // 清空其他岗位已打开的会签、打印及人员详情缓存，按新身份重新加载当前路由。
    window.location.reload();
  }
}
</script>

<template>
  <JpmButton v-if="!authStore.isLogin" quaternary @click="toLogin()">登录</JpmButton>
  <JpmDropdown v-else placement="bottom" trigger="click" :options="options" @select="handleDropdown">
    <div>
      <ButtonIcon>
        <SvgIcon icon="ph:user-circle" class="text-icon-large text-white" :size="iconSize" />
        <span class="text-13px font-500 text-white">{{ authStore.userInfo.userName.replace(/（.*?）/g, '') }}</span>
      </ButtonIcon>
    </div>
  </JpmDropdown>
</template>

<style scoped></style>

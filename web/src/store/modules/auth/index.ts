import { computed, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import { defineStore } from 'pinia';
import { useLoading } from '@sa/hooks';
import { useRouterPush } from '@/hooks/common/router';
import { localStg } from '@/utils/storage';
import { SetupStoreId } from '@/enum';
import { fetchMeApi, loginApi, type AuthUserVO } from '@/service/api/fundGuard';
import { useRouteStore } from '../route';
import { useTabStore } from '../tab';

export type CampusRoleCode = 'ADMIN' | 'OPERATOR' | 'AUDIT' | 'FINANCE' | 'LEADER';

export interface DemoRoleOption {
  code: CampusRoleCode;
  userId: string;
  username: string;
  password: string;
  label: string;
  userName: string;
  dept: string;
}

export const DEMO_ROLES: DemoRoleOption[] = [
  {
    code: 'ADMIN',
    userId: '1001',
    username: 'admin',
    password: 'password123',
    label: '基建与后勤处',
    userName: '周明（基建与后勤处）',
    dept: '基建与后勤处'
  },
  {
    code: 'OPERATOR',
    userId: '1002',
    username: 'operator',
    password: 'password123',
    label: '经办人（基建科）',
    userName: '林青（合同经办）',
    dept: '基建科'
  },
  {
    code: 'AUDIT',
    userId: '1004',
    username: 'audit',
    password: 'password123',
    label: '审计法务处',
    userName: '陈默（审计法务处）',
    dept: '审计法务处'
  },
  {
    code: 'FINANCE',
    userId: '1003',
    username: 'finance',
    password: 'password123',
    label: '计划财务处',
    userName: '唐静（计划财务处）',
    dept: '计划财务处'
  },
  {
    code: 'LEADER',
    userId: '1005',
    username: 'leader',
    password: 'password123',
    label: '分管校领导',
    userName: '王振华（分管校领导）',
    dept: '校领导办公室'
  }
];


export const useAuthStore = defineStore(SetupStoreId.Auth, () => {
  const route = useRoute();
  const { toLogin, redirectFromLogin } = useRouterPush(false);
  const { loading: loginLoading, startLoading, endLoading } = useLoading();

  const savedRole = (localStg.get('demoRole') as CampusRoleCode) || 'ADMIN';
  const currentRoleOption = DEMO_ROLES.find(r => r.code === savedRole) || DEMO_ROLES[0];

  if (localStg.get('token')?.startsWith('fg-demo-token')) localStg.remove('token');

  const token = ref<string>(localStg.get('token') || '');
  const activeRoleCode = ref<CampusRoleCode>(currentRoleOption.code);

  const userInfo: Api.Auth.UserInfo = reactive({
    userId: '',
    userName: currentRoleOption.userName,
    roles: [],
    buttons: ['contract:create', 'payment:apply', 'payment:approve', 'payment:settle']
  });

  const isStaticSuper = computed(() => {
    const { VITE_AUTH_ROUTE_MODE, VITE_STATIC_SUPER_ROLE } = import.meta.env;
    return VITE_AUTH_ROUTE_MODE === 'static' && userInfo.roles.includes(VITE_STATIC_SUPER_ROLE);
  });

  const isLogin = computed(() => Boolean(token.value));

  function applyIdentity(user: AuthUserVO) {
    if (!user.token) throw new Error('未获取到有效的登录凭证');
    localStg.set('token', user.token);
    localStg.set('demoRole', user.role);
    token.value = user.token;
    activeRoleCode.value = user.role;
    userInfo.userId = user.userId;
    userInfo.userName = user.displayName;
    userInfo.roles = user.role === 'ADMIN' ? [import.meta.env.VITE_STATIC_SUPER_ROLE || 'R_SUPER', user.role] : [user.role];
  }

  async function switchDemoRole(code: CampusRoleCode) {
    const found = DEMO_ROLES.find(r => r.code === code);
    if (!found) throw new Error('未知岗位');
    applyIdentity(await loginApi(found.username, found.password));
  }

  async function login(account: string, password: string, redirect = true) {
    startLoading();
    try {
      applyIdentity(await loginApi(account.trim(), password));
      await useRouteStore().initAuthRoute();
      await redirectFromLogin(redirect);
      window.$notification?.success({
        title: '登录成功',
        content: `欢迎进入文华学院设施升级管理系统，${userInfo.userName}`,
        duration: 3000
      });
    } finally {
      endLoading();
    }
  }

  async function resetStore() {
    const routeStore = useRouteStore();
    await routeStore.resetAllRouteCache();
    localStg.remove('token');
    localStg.remove('globalTabs');
    token.value = '';
    userInfo.userId = '';
    userInfo.roles = [];
    useTabStore().clearTabs();

    if (!route.meta.constant) {
      await toLogin();
    }
    await routeStore.resetStore();
  }

  async function initUserInfo() {
    if (!token.value) return;
    try {
      const identity = await fetchMeApi();
      applyIdentity(identity);
    } catch {
      localStg.remove('token');
      token.value = '';
    }
  }

  return {
    token,
    userInfo,
    activeRoleCode,
    isStaticSuper,
    isLogin,
    loginLoading,
    switchDemoRole,
    login,
    resetStore,
    initUserInfo
  };
});

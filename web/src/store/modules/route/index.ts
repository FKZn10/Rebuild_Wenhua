import { computed, nextTick, ref, shallowRef } from 'vue';
import type { RouteRecordRaw } from 'vue-router';
import { defineStore } from 'pinia';
import { useBoolean } from '@sa/hooks';
import type { ElegantConstRoute, LastLevelRouteKey, RouteKey, RoutePath } from '@elegant-router/types';
import { router } from '@/router';
import { SetupStoreId } from '@/enum';
import { createStaticRoutes, getAuthVueRoutes } from '@/router/routes';
import { ROOT_ROUTE } from '@/router/routes/builtin';
import { getRouteName, getRoutePath } from '@/router/elegant/transform';
import { useAuthStore } from '../auth';
import {
  filterAuthRoutesByRoles,
  filterRoutesByDev,
  getBreadcrumbsByRoute,
  getCacheRouteNames,
  getGlobalMenusByAuthRoutes,
  getSelectedMenuKeyPathByKey,
  isRouteExistByRouteName,
  sortRoutesByOrder,
  transformMenuToSearchMenus,
  updateLocaleOfGlobalMenus
} from './shared';

export const useRouteStore = defineStore(SetupStoreId.Route, () => {
  const { bool: isInitConstantRoute, setBool: setIsInitConstantRoute } = useBoolean();
  const { bool: isInitAuthRoute, setBool: setIsInitAuthRoute } = useBoolean();

  const authRouteMode = ref(import.meta.env.VITE_AUTH_ROUTE_MODE || 'static');
  const routeHome = ref<LastLevelRouteKey>((import.meta.env.VITE_ROUTE_HOME || 'home') as LastLevelRouteKey);

  function setRouteHome(routeKey: LastLevelRouteKey) {
    routeHome.value = routeKey;
  }

  const constantRoutes = shallowRef<ElegantConstRoute[]>([]);
  function addConstantRoutes(routes: ElegantConstRoute[]) {
    const map = new Map<string, ElegantConstRoute>();
    routes.forEach(route => map.set(route.name, route));
    constantRoutes.value = Array.from(map.values());
  }

  const authRoutes = shallowRef<ElegantConstRoute[]>([]);
  function addAuthRoutes(routes: ElegantConstRoute[]) {
    const map = new Map<string, ElegantConstRoute>();
    routes.forEach(route => map.set(route.name, route));
    authRoutes.value = Array.from(map.values());
  }

  const removeRouteFns: (() => void)[] = [];

  const menus = ref<App.Global.Menu[]>([]);
  const searchMenus = computed(() => transformMenuToSearchMenus(menus.value));
  const externalLinkMap = ref<Record<string, any>>({});

  function getGlobalMenus(routes: ElegantConstRoute[]) {
    menus.value = getGlobalMenusByAuthRoutes(routes);
  }

  function updateGlobalMenusByLocale() {
    menus.value = updateLocaleOfGlobalMenus(menus.value);
  }

  const cacheRoutes = ref<RouteKey[]>([]);
  const excludeCacheRoutes = ref<RouteKey[]>([]);

  function getCacheRoutes(routes: RouteRecordRaw[]) {
    cacheRoutes.value = getCacheRouteNames(routes);
  }

  async function resetRouteCache(routeKey?: RouteKey) {
    const routeName = routeKey || (router.currentRoute.value.name as RouteKey);
    excludeCacheRoutes.value.push(routeName);
    await nextTick();
    excludeCacheRoutes.value = [];
  }

  async function resetAllRouteCache() {
    if (!cacheRoutes.value.length) return;
    excludeCacheRoutes.value = [...cacheRoutes.value];
    await nextTick();
    excludeCacheRoutes.value = [];
  }

  const breadcrumbs = computed(() => getBreadcrumbsByRoute(router.currentRoute.value, menus.value));

  async function resetStore() {
    const routeStore = useRouteStore();
    routeStore.$reset();
    resetVueRoutes();
    await initConstantRoute();
  }

  function resetVueRoutes() {
    removeRouteFns.forEach(fn => fn());
    removeRouteFns.length = 0;
  }

  async function initConstantRoute() {
    if (isInitConstantRoute.value) return;
    const staticRoute = createStaticRoutes();
    addConstantRoutes(staticRoute.constantRoutes);
    handleConstantAndAuthRoutes();
    setIsInitConstantRoute(true);
  }

  async function initAuthRoute() {
    const authStore = useAuthStore();
    if (!authStore.userInfo.userId) {
      await authStore.initUserInfo();
      if (!authStore.isLogin) return;
    }

    const { authRoutes: staticAuthRoutes } = createStaticRoutes();
    if (authStore.isStaticSuper) {
      addAuthRoutes(staticAuthRoutes);
    } else {
      addAuthRoutes(filterAuthRoutesByRoles(staticAuthRoutes, authStore.userInfo.roles));
    }

    handleConstantAndAuthRoutes();
    handleUpdateRootRouteRedirect(routeHome.value);
    setIsInitAuthRoute(true);
  }

  function handleConstantAndAuthRoutes() {
    const allRoutes = filterRoutesByDev([...constantRoutes.value, ...authRoutes.value]);
    const sortRoutes = sortRoutesByOrder(allRoutes);
    const vueRoutes = getAuthVueRoutes(sortRoutes);
    resetVueRoutes();
    addRoutesToVueRouter(vueRoutes);
    getGlobalMenus(sortRoutes);
    getCacheRoutes(vueRoutes);
  }

  function addRoutesToVueRouter(routes: RouteRecordRaw[]) {
    routes.forEach(route => {
      const removeFn = router.addRoute(route);
      removeRouteFns.push(removeFn);
    });
  }

  function handleUpdateRootRouteRedirect(redirectKey: LastLevelRouteKey) {
    const redirect = getRoutePath(redirectKey) || '/home';
    const rootRoute: RouteRecordRaw = {
      ...ROOT_ROUTE,
      redirect
    } as RouteRecordRaw;
    router.removeRoute(rootRoute.name!);
    router.addRoute(rootRoute);
  }

  async function getIsAuthRouteExist(routePath: RoutePath) {
    const routeName = getRouteName(routePath);
    if (!routeName) return false;
    const { authRoutes: staticAuthRoutes } = createStaticRoutes();
    return isRouteExistByRouteName(routeName, staticAuthRoutes);
  }

  function getSelectedMenuKeyPath(selectedKey: string) {
    return getSelectedMenuKeyPathByKey(selectedKey, menus.value);
  }

  function onRouteSwitchWhenLoggedIn() {
    // noop
  }

  function onRouteSwitchWhenNotLoggedIn() {
    // noop
  }

  return {
    resetStore,
    routeHome,
    setRouteHome,
    menus,
    searchMenus,
    externalLinkMap,
    updateGlobalMenusByLocale,
    cacheRoutes,
    excludeCacheRoutes,
    resetRouteCache,
    resetAllRouteCache,
    breadcrumbs,
    initConstantRoute,
    isInitConstantRoute,
    initAuthRoute,
    isInitAuthRoute,
    getIsAuthRouteExist,
    getSelectedMenuKeyPath,
    onRouteSwitchWhenLoggedIn,
    onRouteSwitchWhenNotLoggedIn,
    authRouteMode
  };
});

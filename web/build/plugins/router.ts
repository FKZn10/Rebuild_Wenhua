import type { RouteMeta } from 'vue-router';
import ElegantVueRouter from '@elegant-router/vue/vite';
import type { RouteKey } from '@elegant-router/types';

export function setupElegantRouter() {
  return ElegantVueRouter({
    layouts: {
      base: 'src/layouts/base-layout/index.vue',
      blank: 'src/layouts/blank-layout/index.vue'
    },
    routePathTransformer(routeName, routePath) {
      const key = routeName as RouteKey;
      if (key === 'login') {
        const modules: UnionKey.LoginModule[] = ['pwd-login', 'code-login', 'register', 'reset-pwd', 'bind-wechat'];
        return `/login/:module(${modules.join('|')})?`;
      }
      return routePath;
    },
    onRouteMetaGen(routeName) {
      const key = routeName as RouteKey;
      const constantRoutes: RouteKey[] = ['login', '403', '404', '500'];

      const metaMap: Record<string, Partial<RouteMeta>> = {
        home: { title: '主页', icon: 'mdi:monitor-dashboard', order: 1, fixedIndexInTab: 0, keepAlive: true },
        'todo-center': { title: '待办中心', icon: 'mdi:checkbox-marked-circle-outline', order: 2, keepAlive: true },
        'project-manage': { title: '项目管理', icon: 'mdi:office-building-cog-outline', order: 3 },
        'project-manage_repair': { title: '修缮申报与立项', icon: 'mdi:wrench-clock-outline', order: 1, keepAlive: true },
        'project-manage_procurement': { title: '采购结果登记', icon: 'mdi:cart-check', order: 2, keepAlive: true },
        'project-manage_counterparty': { title: '参建单位', icon: 'mdi:domain', order: 3, keepAlive: true },
        'project-manage_board': { title: '项目看板', icon: 'mdi:view-dashboard-outline', order: 4, keepAlive: true },
        contract: { title: '合同管理', icon: 'mdi:file-document-multiple-outline', order: 4 },
        contract_list: { title: '合同会签与台账', icon: 'mdi:file-document-edit-outline', order: 1, keepAlive: true },
        contract_change: { title: '变更签证', icon: 'mdi:file-swap-outline', order: 2, keepAlive: true },
        construction: { title: '施工过程管理', icon: 'mdi:hard-hat', order: 5, keepAlive: true },
        pay: { title: '资金管理', icon: 'mdi:cash-multiple', order: 6 },
        'pay_contract-pay': { title: '资金支付申请', icon: 'mdi:credit-card-check-outline', order: 1, keepAlive: true },
        'pay_budget-ledger': { title: '经费台账', icon: 'mdi:wallet-outline', order: 2, keepAlive: true },
        'pay_contract-total': { title: '资金使用一览表', icon: 'mdi:table-large', order: 3, keepAlive: true },
        pay_settlement: { title: '工程结算台账', icon: 'mdi:calculator-variant-outline', order: 4, keepAlive: true },
        'pay_fund-ledger': { title: '资金流水对账', icon: 'mdi:bank-transfer', order: 5, keepAlive: true },
        'flow-manage': { title: '流程管理', icon: 'mdi:sitemap-outline', order: 7, keepAlive: true },
        ledger: { title: '资金流水对账', icon: 'mdi:bank-transfer', hideInMenu: true, keepAlive: true },
        login: { title: '登录', constant: true, hideInMenu: true },
        '403': { title: '无权限', constant: true, hideInMenu: true },
        '404': { title: '页面不存在', constant: true, hideInMenu: true },
        '500': { title: '服务器错误', constant: true, hideInMenu: true }
      };

      const meta: Partial<RouteMeta> = {
        title: key,
        i18nKey: `route.${key}` as App.I18n.I18nKey,
        ...(metaMap[key] || {})
      };

      if (constantRoutes.includes(key)) {
        meta.constant = true;
        meta.hideInMenu = true;
      }

      return meta;
    }
  });
}

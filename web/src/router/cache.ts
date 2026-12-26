import type { Component } from 'vue';
import { defineAsyncComponent, defineComponent, h } from 'vue';
import type { RouteRecordRaw } from 'vue-router';

/**
 * 把路由组件包装成「组件名 === 路由名」的副本。
 *
 * 为什么必须这么做：
 * KeepAlive 的 include / exclude 匹配的是【组件名】（Component.name / Component.__name），
 * 而 cacheRoutes 里存的是【路由名】。项目里的页面几乎都是 `<script setup>` 且没有
 * `defineOptions({ name })`，编译后组件名一律是 `index`（几百个 index.vue 同名），
 * 路由名形如 `pay_contractpay` / `CommonForms_ResumeWork`。
 * 两者永远不可能相等 → include 永不命中 → 页面每次切页签都被卸载重建 → onMounted 重新拉数据。
 *
 * 包一层 `name = 路由名` 的壳以后，include/exclude 传路由名即可精确命中，
 * 同时也让「关闭页签时 exclude 清理缓存」真正生效。
 */
export function withRouteName(component: RouteRecordRaw['component'], routeName: string) {
  // 路由组件可能是 () => import('...') 懒加载函数，也可能是同步组件对象
  const target =
    typeof component === 'function' ? defineAsyncComponent(component as () => Promise<any>) : (component as Component);

  return defineComponent({
    name: routeName,
    inheritAttrs: false,
    setup(_, { attrs, slots }) {
      // 路由 props（如 CommonForms 的 tCodeStr）会以 attrs 形式透传，
      // 内层组件声明了对应 props，因此能正常接收到
      return () => h(target, attrs, slots);
    }
  });
}

/**
 * 给「需要缓存」的叶子路由加上与路由名同名的组件名。
 *
 * ⚠️ 只处理叶子路由（无 children 的节点），与 getCacheRouteNames 的收集口径保持一致：
 * 有 children 的节点挂的是 layout 组件，缓存它没有任何意义，反而会污染组件名。
 */
export function applyCacheComponentNames(routes: RouteRecordRaw[]) {
  routes.forEach(route => {
    if (route.children?.length) {
      applyCacheComponentNames(route.children);
      return;
    }

    if (route.component && route.meta?.keepAlive && route.name) {
      route.component = withRouteName(route.component, String(route.name));
    }
  });
}

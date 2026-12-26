import type { PiniaPluginContext, StateTree } from 'pinia';
import { SetupStoreId } from '@/enum';

const initialStateCache = new Map<string, StateTree>();

/**
 * 循环安全的深拷贝。
 *
 * 背景：jsonClone（klona/json）不支持循环引用——一旦 store 状态里存在环
 * （例如：表单规则树、组件实例、响应式对象互相引用），klona 会无限递归，
 * 抛出 `RangeError: Maximum call stack size exceeded`，导致应用挂载即崩溃、
 * 部署后页面无法访问。
 *
 * 这里用 WeakMap 记录「已克隆对象 → 克隆结果」，遇到环直接复用已克隆的引用，
 * 从而打断递归。环在克隆结果中仍保持共享引用（语义一致），但不影响正常数据。
 */
function safeJsonClone<T>(data: T): T {
  if (data === null || typeof data !== 'object') return data;

  const seen = new WeakMap<object, any>();

  function clone(value: any): any {
    if (value === null || typeof value !== 'object') return value;

    if (seen.has(value)) return seen.get(value);

    if (Array.isArray(value)) {
      const arr: any[] = [];
      seen.set(value, arr);
      value.forEach(item => arr.push(clone(item)));
      return arr;
    }

    const obj: Record<string, any> = {};
    seen.set(value, obj);
    Object.keys(value).forEach(key => {
      obj[key] = clone((value as any)[key]);
    });

    return obj;
  }

  return clone(data);
}

/**
 * The plugin reset the state of the store which is written by setup syntax
 *
 * @param context
 */
export function resetSetupStore(context: PiniaPluginContext) {
  const setupSyntaxIds = Object.values(SetupStoreId) as string[];
  const id = context.store.$id;

  if (setupSyntaxIds.includes(id)) {
    if (!initialStateCache.has(id)) {
      // 使用循环安全的深拷贝，避免 store 状态含环时 klona 递归溢出
      initialStateCache.set(id, safeJsonClone(context.store.$state) as StateTree);
    }

    const defaultStore = initialStateCache.get(id) as StateTree;

    context.store.$reset = () => {
      context.store.$patch(defaultStore);
    };
  }
}

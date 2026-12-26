declare module 'sm-crypto';
declare module 'decimal.js' {
  export class Decimal {
    constructor(value: number | string);
    isNaN(): boolean;
    isZero(): boolean;
    toFixed(digits?: number): string;
    toDecimalPlaces(digits: number, rounding?: number): Decimal;
    plus(other: number | string | Decimal): Decimal;
    minus(other: number | string | Decimal): Decimal;
    times(other: number | string | Decimal): Decimal;
    dividedBy(other: number | string | Decimal): Decimal;
    comparedTo(other: number | string | Decimal): number;
    static ROUND_DOWN: number;
  }
}

export {};

declare global {
  export interface Window {
    /** NProgress instance */
    NProgress?: import('nprogress').NProgress;
    /** Loading bar instance */
    $loadingBar?: import('naive-ui').LoadingBarProviderInst;
    /** Dialog instance */
    $dialog?: import('naive-ui').DialogProviderInst;
    /** Message instance */
    $message?: import('naive-ui').MessageProviderInst;
    /** Notification instance */
    $notification?: import('naive-ui').NotificationProviderInst;
    /** Jpm 统一消息提示 / JS 弹窗封装（setupJpm 挂载） */
    $jpm?: import('@/components/jpmUi').JpmFeedback;
    /** 全局函数聚合（installBuiltInFun 挂载）：内置函数库 + utils 全量 + $store */
    $fun?: import('@/utils/builtInFun').BuiltInFun;
    /** utils 通用工具聚合（installUtils 挂载） */
    $utils?: import('@/utils').Utils;
  }

  /** Build time of the project */
  export const BUILD_TIME: string;
}

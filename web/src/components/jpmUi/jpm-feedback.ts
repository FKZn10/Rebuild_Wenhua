/**
 * 基于 naive-ui 的 JS 弹出信息组件封装。
 *
 * 统一挂载到 window.$jpm：
 * - $jpm.$message      消息提示（success / error / warning / info / loading）
 * - $jpm.$notification 通知（success / error / warning / info / create）
 * - $jpm.$dialog       对话框（success / warning / error / info / create）
 * - $jpm.$console      控制台统一输出（见 jpm-console.ts）
 *
 * 实现要点：
 * - naive-ui 的 message/dialog/notification 实例由 app-provider.vue 挂载到 window.$message 等，
 *   本封装通过 getter 惰性引用，避免在 Provider 就绪前调用即抛错；
 * - 实例未就绪时优雅降级：console.warn 提示一次，不抛出异常。
 */
import type { VNodeChild } from 'vue';
import type { MessageOptions, MessageReactive } from 'naive-ui';
import type { NotificationOptions, NotificationReactive } from 'naive-ui';
import type { DialogOptions, DialogReactive } from 'naive-ui';
import { getJpmConsole } from './jpm-console';

export type JpmMessageContent = string | (() => VNodeChild);

export interface JpmMessageApi {
  success(content: JpmMessageContent, options?: MessageOptions): MessageReactive | undefined;
  error(content: JpmMessageContent, options?: MessageOptions): MessageReactive | undefined;
  warning(content: JpmMessageContent, options?: MessageOptions): MessageReactive | undefined;
  info(content: JpmMessageContent, options?: MessageOptions): MessageReactive | undefined;
  loading(content: JpmMessageContent, options?: MessageOptions): MessageReactive | undefined;
  destroyAll(): void;
}

export interface JpmNotificationApi {
  create(options: NotificationOptions): NotificationReactive | undefined;
  success(options: NotificationOptions): NotificationReactive | undefined;
  error(options: NotificationOptions): NotificationReactive | undefined;
  warning(options: NotificationOptions): NotificationReactive | undefined;
  info(options: NotificationOptions): NotificationReactive | undefined;
}

export interface JpmDialogApi {
  create(options: DialogOptions): DialogReactive | undefined;
  success(options: DialogOptions): DialogReactive | undefined;
  warning(options: DialogOptions): DialogReactive | undefined;
  error(options: DialogOptions): DialogReactive | undefined;
  info(options: DialogOptions): DialogReactive | undefined;
}

export interface JpmFeedback {
  $message: JpmMessageApi;
  $notification: JpmNotificationApi;
  $dialog: JpmDialogApi;
  $console: ReturnType<typeof getJpmConsole>;
}

/** 实例未就绪时的降级提示（每个实例只提示一次） */
const warned = new Set<string>();

function warnOnce(key: string, name: string) {
  if (warned.has(key)) return;
  warned.add(key);
  getJpmConsole().warn(`${name} 实例未就绪：请确认 AppProvider 已挂载（window.${name}）`);
}

const messageDefaults: MessageOptions = { duration: 3000, closable: true };

const messageApi: JpmMessageApi = {
  success(content, options) {
    if (!window.$message) {
      warnOnce('message', '$message');
      return undefined;
    }
    return window.$message.success(content, { ...messageDefaults, ...options });
  },
  error(content, options) {
    if (!window.$message) {
      warnOnce('message', '$message');
      return undefined;
    }
    return window.$message.error(content, { ...messageDefaults, ...options });
  },
  warning(content, options) {
    if (!window.$message) {
      warnOnce('message', '$message');
      return undefined;
    }
    return window.$message.warning(content, { ...messageDefaults, ...options });
  },
  info(content, options) {
    if (!window.$message) {
      warnOnce('message', '$message');
      return undefined;
    }
    return window.$message.info(content, { ...messageDefaults, ...options });
  },
  loading(content, options) {
    if (!window.$message) {
      warnOnce('message', '$message');
      return undefined;
    }
    return window.$message.loading(content, { ...messageDefaults, ...options });
  },
  destroyAll() {
    window.$message?.destroyAll();
  }
};

const notificationApi: JpmNotificationApi = {
  create(options) {
    if (!window.$notification) {
      warnOnce('notification', '$notification');
      return undefined;
    }
    return window.$notification.create(options);
  },
  success(options) {
    if (!window.$notification) {
      warnOnce('notification', '$notification');
      return undefined;
    }
    return window.$notification.success(options);
  },
  error(options) {
    if (!window.$notification) {
      warnOnce('notification', '$notification');
      return undefined;
    }
    return window.$notification.error(options);
  },
  warning(options) {
    if (!window.$notification) {
      warnOnce('notification', '$notification');
      return undefined;
    }
    return window.$notification.warning(options);
  },
  info(options) {
    if (!window.$notification) {
      warnOnce('notification', '$notification');
      return undefined;
    }
    return window.$notification.info(options);
  }
};

const dialogDefaults: Partial<DialogOptions> = { maskClosable: false };

const dialogApi: JpmDialogApi = {
  create(options) {
    if (!window.$dialog) {
      warnOnce('dialog', '$dialog');
      return undefined;
    }
    return window.$dialog.create({ ...dialogDefaults, ...options });
  },
  success(options) {
    if (!window.$dialog) {
      warnOnce('dialog', '$dialog');
      return undefined;
    }
    return window.$dialog.success({ ...dialogDefaults, ...options });
  },
  warning(options) {
    if (!window.$dialog) {
      warnOnce('dialog', '$dialog');
      return undefined;
    }
    return window.$dialog.warning({ ...dialogDefaults, ...options });
  },
  error(options) {
    if (!window.$dialog) {
      warnOnce('dialog', '$dialog');
      return undefined;
    }
    return window.$dialog.error({ ...dialogDefaults, ...options });
  },
  info(options) {
    if (!window.$dialog) {
      warnOnce('dialog', '$dialog');
      return undefined;
    }
    return window.$dialog.info({ ...dialogDefaults, ...options });
  }
};

/** 全局单例 */
export const $jpm: JpmFeedback = {
  $message: messageApi,
  $notification: notificationApi,
  $dialog: dialogApi,
  $console: getJpmConsole()
};

let installed = false;

/**
 * 统一挂载 window.$jpm（幂等，可重复调用）。
 * 建议在 main.ts 中调用；注意不依赖 Provider 立即就绪（惰性读取 window.$message 等）。
 */
export function setupJpm(): JpmFeedback {
  if (installed) return $jpm;
  installed = true;
  window.$jpm = $jpm;
  return $jpm;
}

export default $jpm;

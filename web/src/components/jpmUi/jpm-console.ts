/**
 * 基于 console 的控制台消息提示组件封装。
 *
 * 统一行为：
 * - 统一前缀标签 `[Jpm]`（可通过配置修改）
 * - 自动附加时间戳（HH:mm:ss）
 * - 分级方法：log / info / warn / error / debug / table / group / groupEnd
 * - debug 仅在开发环境输出（可通过配置强制开启/关闭）
 * - 全局开关可控制所有输出（如生产环境关闭冗余日志）
 */

export interface JpmConsoleConfig {
  /** 统一前缀标签，默认 '[Jpm]' */
  prefix?: string;
  /** 是否启用（false 时所有方法静默），默认 true */
  enabled?: boolean;
  /** 是否输出 debug 级别，默认等于 import.meta.env.DEV */
  debugEnabled?: boolean;
  /** 是否附带时间戳，默认 true */
  showTimestamp?: boolean;
}

export interface JpmConsoleApi {
  log(...args: unknown[]): void;
  info(...args: unknown[]): void;
  warn(...args: unknown[]): void;
  error(...args: unknown[]): void;
  debug(...args: unknown[]): void;
  table(data: unknown): void;
  group(label?: string): void;
  groupEnd(): void;
  /** 更新运行时配置（后续输出立即生效） */
  configure(config: JpmConsoleConfig): void;
}

const DEFAULT_CONFIG: Required<JpmConsoleConfig> = {
  prefix: '[Jpm]',
  enabled: true,
  debugEnabled: import.meta.env.DEV,
  showTimestamp: true
};

function formatTime(date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

/**
 * 创建控制台消息提示实例。
 * @param config 可选初始配置
 */
export function createJpmConsole(config: JpmConsoleConfig = {}): JpmConsoleApi {
  let current = { ...DEFAULT_CONFIG, ...config };

  /** 组装统一前缀参数（前缀 + 时间戳） */
  function buildPrefix(): unknown[] {
    const parts: unknown[] = [current.prefix];
    if (current.showTimestamp) {
      parts.push(formatTime());
    }
    return parts;
  }

  function shouldOutput(level: 'debug' | 'normal'): boolean {
    if (!current.enabled) return false;
    if (level === 'debug' && !current.debugEnabled) return false;
    return true;
  }

  return {
    log(...args) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.log(...buildPrefix(), ...args);
    },
    info(...args) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.info(
        '%c' + current.prefix + (current.showTimestamp ? ` ${formatTime()}` : ''),
        'color:#2080f0;font-weight:bold',
        ...args
      );
    },
    warn(...args) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.warn(...buildPrefix(), ...args);
    },
    error(...args) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.error(...buildPrefix(), ...args);
    },
    debug(...args) {
      if (!shouldOutput('debug')) return;
      // eslint-disable-next-line no-console
      console.debug(
        '%c' + current.prefix + (current.showTimestamp ? ` ${formatTime()}` : ''),
        'color:#8a919f;font-weight:bold',
        ...args
      );
    },
    table(data) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.table(data);
    },
    group(label) {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.group(...buildPrefix(), ...(label ? [label] : []));
    },
    groupEnd() {
      if (!shouldOutput('normal')) return;
      // eslint-disable-next-line no-console
      console.groupEnd();
    },
    configure(newConfig) {
      current = { ...current, ...newConfig };
    }
  };
}

/** 全局单例控制台实例（避免重复创建） */
let consoleInstance: JpmConsoleApi | null = null;

export function getJpmConsole(): JpmConsoleApi {
  if (!consoleInstance) {
    consoleInstance = createJpmConsole();
  }
  return consoleInstance;
}

export default getJpmConsole();

import { create, AxiosError } from 'axios';
import type { AxiosResponse, CreateAxiosDefaults, InternalAxiosRequestConfig } from 'axios';
import axiosRetry from 'axios-retry';
import { nanoid } from '@sa/utils';
import { createAxiosConfig, createDefaultOptions, createRetryOptions } from './options';
import { transformResponse } from './shared';
import { BACKEND_ERROR_CODE, REQUEST_ID_KEY } from './constant';
import type {
  CustomAxiosRequestConfig,
  FlatRequestInstance,
  MappedType,
  RequestInstance,
  RequestOption,
  ResponseType
} from './type';

/**
 * 轻量日志适配器接口（供外部注入，未注入时拦截器内 noop，向后兼容）。
 * 结构与 src/utils/logger/types.ts 的 LoggerAdapter 等价，结构化类型兼容。
 */
export interface AxiosLoggerAdapter {
  debug(message: string, payload?: Record<string, any>, category?: string): void;
  info(message: string, payload?: Record<string, any>, category?: string): void;
  warn(message: string, payload?: Record<string, any>, category?: string): void;
  error(message: string, payload?: Record<string, any>, category?: string): void;
}

/** noop logger，未注入时使用 */
const noopLogger: AxiosLoggerAdapter = {
  debug() {},
  info() {},
  warn() {},
  error() {}
};

/** 当前注入的 logger 实例 */
let injectedLogger: AxiosLoggerAdapter = noopLogger;

/**
 * 注入日志适配器（由 src/service/request/index.ts 在初始化时调用）。
 * 注入后所有 axios 拦截器将自动记录请求入参与耗时。
 */
export function setLogger(logger: AxiosLoggerAdapter): void {
  injectedLogger = logger;
}

/** 获取请求开始时间戳（挂在 config 上的自定义字段） */
function getLogStartTime(config: InternalAxiosRequestConfig): number | undefined {
  return (config as any).__logStartTime;
}

function setLogStartTime(config: InternalAxiosRequestConfig): void {
  (config as any).__logStartTime = Date.now();
}

/** 计算请求耗时 */
function calcDuration(config: InternalAxiosRequestConfig): number | undefined {
  const start = getLogStartTime(config);
  if (!start) return undefined;
  return Date.now() - start;
}

function createCommonRequest<
  ResponseData,
  ApiData = ResponseData,
  State extends Record<string, unknown> = Record<string, unknown>
>(axiosConfig?: CreateAxiosDefaults, options?: Partial<RequestOption<ResponseData, ApiData, State>>) {
  const opts = createDefaultOptions<ResponseData, ApiData, State>(options);

  const axiosConf = createAxiosConfig(axiosConfig);
  const instance = create(axiosConf);

  const abortControllerMap = new Map<string, AbortController>();

  // config axios retry
  const retryOptions = createRetryOptions(axiosConf);
  axiosRetry(instance, retryOptions);

  instance.interceptors.request.use(conf => {
    const config: InternalAxiosRequestConfig = { ...conf };

    // set request id
    const requestId = nanoid();
    config.headers.set(REQUEST_ID_KEY, requestId);

    // 记录请求开始时间（供响应拦截器计算耗时）
    setLogStartTime(config);

    // config abort controller
    if (!config.signal) {
      const abortController = new AbortController();
      config.signal = abortController.signal;
      abortControllerMap.set(requestId, abortController);
    }

    // 请求发起日志（dev 全记，prod 通过级别过滤控制）
    try {
      injectedLogger.debug(
        '接口请求',
        {
          method: config.method,
          url: config.url,
          params: config.params,
          data: config.data,
          requestId
        },
        'http'
      );
    } catch {
      // 日志采集失败不影响主流程
    }

    // handle config by hook
    const handledConfig = opts.onRequest?.(config) || config;

    return handledConfig;
  });

  instance.interceptors.response.use(
    async response => {
      const responseType: ResponseType = (response.config?.responseType as ResponseType) || 'json';

      await transformResponse(response);

      // 成功响应日志（含耗时）
      try {
        const duration = calcDuration(response.config);
        const requestId = response.config.headers?.[REQUEST_ID_KEY] as string;
        // 慢请求告警（>3s）
        if (duration && duration > 3000) {
          injectedLogger.warn(
            '慢接口请求',
            { method: response.config.method, url: response.config.url, requestId, duration },
            'http'
          );
        }
      } catch {
        // 忽略
      }

      if (responseType !== 'json' || opts.isBackendSuccess(response)) {
        return Promise.resolve(response);
      }

      const fail = await opts.onBackendFail(response, instance);
      if (fail) {
        return fail;
      }

      const backendError = new AxiosError<ResponseData>(
        'the backend request error',
        BACKEND_ERROR_CODE,
        response.config,
        response.request,
        response
      );

      await opts.onError(backendError);

      return Promise.reject(backendError);
    },
    async (error: AxiosError<ResponseData>) => {
      await opts.onError(error);

      return Promise.reject(error);
    }
  );

  function cancelAllRequest() {
    abortControllerMap.forEach(abortController => {
      abortController.abort();
    });
    abortControllerMap.clear();
  }

  return {
    instance,
    opts,
    cancelAllRequest
  };
}

/**
 * create a request instance
 *
 * @param axiosConfig axios config
 * @param options request options
 */
export function createRequest<ResponseData, ApiData, State extends Record<string, unknown>>(
  axiosConfig?: CreateAxiosDefaults,
  options?: Partial<RequestOption<ResponseData, ApiData, State>>
) {
  const { instance, opts, cancelAllRequest } = createCommonRequest<ResponseData, ApiData, State>(axiosConfig, options);

  const request: RequestInstance<ApiData, State> = async function request<
    T extends ApiData = ApiData,
    R extends ResponseType = 'json'
  >(config: CustomAxiosRequestConfig) {
    const response: AxiosResponse<ResponseData> = await instance(config);

    const responseType = response.config?.responseType || 'json';

    if (responseType === 'json') {
      return opts.transform(response);
    }

    return response.data as MappedType<R, T>;
  } as RequestInstance<ApiData, State>;

  request.cancelAllRequest = cancelAllRequest;
  request.state = {} as State;

  return request;
}

/**
 * create a flat request instance
 *
 * The response data is a flat object: { data: any, error: AxiosError }
 *
 * @param axiosConfig axios config
 * @param options request options
 */
export function createFlatRequest<ResponseData, ApiData, State extends Record<string, unknown>>(
  axiosConfig?: CreateAxiosDefaults,
  options?: Partial<RequestOption<ResponseData, ApiData, State>>
) {
  const { instance, opts, cancelAllRequest } = createCommonRequest<ResponseData, ApiData, State>(axiosConfig, options);

  const flatRequest: FlatRequestInstance<ResponseData, ApiData, State> = async function flatRequest<
    T extends ApiData = ApiData,
    R extends ResponseType = 'json'
  >(config: CustomAxiosRequestConfig) {
    try {
      const response: AxiosResponse<ResponseData> = await instance(config);

      const responseType = response.config?.responseType || 'json';

      if (responseType === 'json') {
        const data = await opts.transform(response);

        return { data, error: null, response };
      }

      return { data: response.data as MappedType<R, T>, error: null, response };
    } catch (error) {
      return { data: null, error, response: (error as AxiosError<ResponseData>).response };
    }
  } as FlatRequestInstance<ResponseData, ApiData, State>;

  flatRequest.cancelAllRequest = cancelAllRequest;
  flatRequest.state = {
    ...opts.defaultState
  } as State;

  return flatRequest;
}

export { BACKEND_ERROR_CODE, REQUEST_ID_KEY };
export type * from './type';
export type { CreateAxiosDefaults, AxiosError };

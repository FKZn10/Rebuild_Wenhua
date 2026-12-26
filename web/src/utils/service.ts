import json5 from 'json5';

/**
 * Create service config by current env
 *
 * @param env The current env
 */
export function createServiceConfig(env: Env.ImportMeta) {
  const { VITE_SERVICE_BASE_URL, VITE_OTHER_SERVICE_BASE_URL } = env;

  let other = {} as Record<App.Service.OtherBaseURLKey, string>;
  try {
    other = json5.parse(VITE_OTHER_SERVICE_BASE_URL);
  } catch {
    // eslint-disable-next-line no-console
    console.error('VITE_OTHER_SERVICE_BASE_URL is not a valid json5 string');
  }

  const httpConfig: App.Service.SimpleServiceConfig = {
    baseURL: VITE_SERVICE_BASE_URL,
    other
  };

  const otherHttpKeys = Object.keys(httpConfig.other) as App.Service.OtherBaseURLKey[];

  const otherConfig: App.Service.OtherServiceConfigItem[] = otherHttpKeys.map(key => {
    return {
      key,
      baseURL: httpConfig.other[key],
      proxyPattern: createProxyPattern(key)
    };
  });

  const config: App.Service.ServiceConfig = {
    baseURL: httpConfig.baseURL,
    proxyPattern: createProxyPattern(),
    other: otherConfig
  };

  return config;
}

/**
 * get backend service base url
 *
 * @param env - the current env
 * @param isProxy - if use proxy
 */
export function getServiceBaseURL(env: Env.ImportMeta, isProxy: boolean) {
  const { baseURL, other } = createServiceConfig(env);

  const otherBaseURL = {} as Record<App.Service.OtherBaseURLKey, string>;

  other.forEach(item => {
    otherBaseURL[item.key] = isProxy ? item.proxyPattern : item.baseURL;
  });

  return {
    baseURL: isProxy ? createProxyPattern() : baseURL,
    otherBaseURL
  };
}

/**
 * Get proxy pattern of backend service base url
 *
 * @param key If not set, will use the default key
 */
function createProxyPattern(key?: App.Service.OtherBaseURLKey) {
  if (!key) {
    return '/proxy-default';
  }

  return `/proxy-${key}`;
}

export function getBaseURL() {
  const isHttpProxy = import.meta.env.DEV && import.meta.env.VITE_HTTP_PROXY === 'Y';
  return getServiceBaseURL(import.meta.env, isHttpProxy).baseURL;
}

function commonXMLRequest<T>(params: Api.Common.XmlParams): Promise<T> {
  const { method, url, async = true, requestHeader, timeout, body } = params;
  return new Promise<T>((resolve, reject) => {
    const xhr = new XMLHttpRequest();

    xhr.open(method ?? 'GET', url ?? '', async);
    if (timeout !== undefined) xhr.timeout = timeout;

    for (const item of requestHeader) xhr.setRequestHeader(item.name, item.value);

    xhr.onload = () => {
      if (xhr.status == 200 && xhr.status < 300) {
        try {
          const res = JSON.parse(xhr.response) as T;
          resolve(res);
        } catch {
          resolve(xhr.response as unknown as T);
        }
      } else reject(new Error(`http status:${xhr.status}`));
    };

    xhr.onerror = () => reject(new Error('network error'));
    xhr.ontimeout = () => reject(new Error('request timeout'));

    xhr.send(body ?? null);
  });
}

function buildQuery(data: Record<string, any>): string {
  return Object.entries(data)
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`)
    .join('&');
}

export function getLowCodeApi(code: string, type: string) {
  const baseURL = getBaseURL();
  return commonXMLRequest<{ success: boolean; data: Array<{ syId: string; syState?: string; [key: string]: any }> }>({
    method: 'GET',
    url: `${baseURL}/api/customDesign/v1/sysForm/getSysFormByCode?code=${encodeURIComponent(code)}`,
    async: true,
    timeout: 3600000,
    requestHeader: [{ name: 'token', value: getToken() }]
  })
    .then(res => {
      if (!res.success || !res.data || res.data.length === 0) {
        return '';
      }
      // 优先取最新启用的表单（syState === 'true'）
      const enabledForms = res.data.filter(
        item => item.syState === 'true' || item.syState === '启用' || item.syState === '1'
      );
      const sysForm = enabledForms.length > 0 ? enabledForms[0] : res.data[0];
      if (!sysForm?.syId) return '';
      const syId = sysForm.syId;
      if (type === 'list') {
        return `${baseURL}/custom/v1/custom/selectList/${syId}`;
      } else if (type === 'create') {
        return `${baseURL}/custom/v1/custom/createOrUpdate/${syId}`;
      } else {
        return `${baseURL}/custom/v1/custom/selectById/${syId}?id=`;
      }
    })
    .catch(() => {
      return '';
    });
}

/**
 * 根据文档模版编码获取最新启用的低代码表单 syId
 *
 * @param code 文档模版编码（tCode）
 * @returns 启用表单的 syId，未找到返回空字符串
 */
export function getLowCodeSyId(code: string): Promise<string> {
  const baseURL = getBaseURL();
  return commonXMLRequest<{ success: boolean; data: Array<{ syId: string; syState?: string; [key: string]: any }> }>({
    method: 'GET',
    url: `${baseURL}/api/customDesign/v1/sysForm/getSysFormByCode?code=${encodeURIComponent(code)}`,
    async: true,
    timeout: 3600000,
    requestHeader: [{ name: 'token', value: getToken() }]
  })
    .then(res => {
      if (!res.success || !res.data || res.data.length === 0) {
        return '';
      }
      const enabledForms = res.data.filter(
        item => item.syState === 'true' || item.syState === '启用' || item.syState === '1'
      );
      const sysForm = enabledForms.length > 0 ? enabledForms[0] : res.data[0];
      return sysForm?.syId || '';
    })
    .catch(() => {
      return '';
    });
}

export function gatDataByUrl<T>(url: string, type: string, data: any, synchronous = true) {
  let urlStr: string = url;
  let body: string | null = null;
  const method = type.toLocaleLowerCase();
  if (method == 'get') {
    const query = buildQuery(data);
    if (query) urlStr += '?' + query;
  } else body = JSON.stringify(data);

  return commonXMLRequest<{ success: boolean; data: T }>({
    method,
    url: urlStr,
    async: synchronous,
    timeout: synchronous ? 3600000 : undefined,
    body,
    requestHeader: [
      { name: 'token', value: getToken() },
      ...(method == 'post' ? [{ name: 'Content-Type', value: 'application/json;charset=UTF-8' }] : [])
    ]
  }).then(res => {
    if (res.success) {
      return res.data;
    }
    return Promise.reject('获取数据失败');
  });
}

export function gatDataByUrlNotFilter<R>(url: string, type: string, data: any) {
  let urlStr = url;
  const method = type.toUpperCase();
  let body: string | null = null;

  if (method === 'GET') {
    const q = buildQuery(data);
    if (q) urlStr += '?' + q;
  } else {
    body = JSON.stringify(data);
  }

  return commonXMLRequest<R>({
    method,
    url: urlStr,
    async: true,
    timeout: 3600000,
    requestHeader: [
      { name: 'token', value: getToken() },
      ...(method !== 'GET' ? [{ name: 'Content-Type', value: 'application/json;charset=UTF-8' }] : [])
    ],
    body
  });
}

export function getToken() {
  try {
    const raw = localStorage.getItem('SOY_token');
    return raw ? JSON.parse(raw) : '';
  } catch {
    return '';
  }
}

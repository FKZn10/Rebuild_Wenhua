import { localStg } from '@/utils/storage';

export interface CommonResponse<T> {
  code: number;
  message: string;
  data: T;
  success: boolean;
}

export interface PageResult<T> {
  rows: T[];
  total: number;
}

export class ApiError extends Error {
  code: number;
  httpStatus: number;

  constructor(message: string, code = 50001, httpStatus = 500) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.httpStatus = httpStatus;
  }
}

export function buildQueryString(params?: Record<string, any>): string {
  if (!params) return '';
  const search = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v === undefined || v === null || v === '') return;
    search.set(k, String(v));
  });
  const str = search.toString();
  return str ? `?${str}` : '';
}

export async function apiRequest<T>(
  url: string,
  options: {
    method?: 'GET' | 'POST' | 'PUT' | 'DELETE';
    body?: any;
    params?: Record<string, any>;
    timeoutMs?: number;
  } = {}
): Promise<T> {
  const { method = 'GET', body, params, timeoutMs = 15000 } = options;
  const fullUrl = `${url}${buildQueryString(params)}`;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  const headers: Record<string, string> = {
    Accept: 'application/json'
  };
  const token = localStg.get('token');
  if (token && url !== '/api/v1/auth/login' && !token.startsWith('fg-demo-token')) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  try {
    const resp = await fetch(fullUrl, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal: controller.signal
    });

    const text = await resp.text();
    let parsed: CommonResponse<T> | null = null;
    try {
      parsed = text ? (JSON.parse(text) as CommonResponse<T>) : null;
    } catch {
      parsed = null;
    }

    if (resp.status === 401 && headers.Authorization && token === localStg.get('token')) {
      localStg.remove('token');
      if (url !== '/api/v1/auth/me') window.location.reload();
    }
    if (!resp.ok || !parsed || !parsed.success) {
      const msg = parsed?.message || `请求失败（HTTP ${resp.status}）`;
      const code = parsed?.code ?? resp.status;
      throw new ApiError(msg, code, resp.status);
    }

    return parsed.data;
  } finally {
    clearTimeout(timer);
  }
}

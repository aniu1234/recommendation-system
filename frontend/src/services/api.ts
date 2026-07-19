import type {
  BehaviorEvent,
  Dashboard,
  EngineOverview,
  Product,
  RecommendQuery,
  RecommendResult,
  StrategyPolicy,
  StrategyPolicyDraft
} from '../types/api';

const REQUEST_TIMEOUT_MS = 12_000;

async function request<T>(url: string, options?: RequestInit): Promise<T> {
  const controller = new AbortController();
  let timedOut = false;
  const forwardAbort = () => controller.abort();
  const timeout = window.setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, REQUEST_TIMEOUT_MS);
  options?.signal?.addEventListener('abort', forwardAbort, { once: true });

  let response: Response;
  try {
    response = await fetch(url, {
      ...options,
      signal: controller.signal,
      headers: {
        'Content-Type': 'application/json',
        ...(options?.headers || {})
      }
    });
  } catch (error) {
    if (timedOut) {
      throw new Error('请求超时，请检查服务状态后重试');
    }
    throw error;
  } finally {
    window.clearTimeout(timeout);
    options?.signal?.removeEventListener('abort', forwardAbort);
  }

  if (!response.ok) {
    const body = await response.text();
    try {
      const parsed = JSON.parse(body) as { message?: string };
      throw new Error(parsed.message || `Request failed: ${response.status}`);
    } catch (error) {
      if (error instanceof SyntaxError) {
        throw new Error(body || `Request failed: ${response.status}`);
      }
      throw error;
    }
  }

  return response.json() as Promise<T>;
}

function adminHeaders(): HeadersInit {
  const token = window.sessionStorage.getItem('rec-admin-token');
  return token ? { 'X-Admin-Token': token } : {};
}

export function fetchDashboard() {
  return request<Dashboard>('/api/dashboard');
}

export function fetchEngineOverview() {
  return request<EngineOverview>('/api/engine/overview');
}

export function fetchProducts(limit = 24) {
  return request<Product[]>(`/api/engine/products?limit=${limit}`);
}

export function fetchStrategyPolicy() {
  return request<StrategyPolicy>('/api/engine/policy');
}

export function fetchStrategyPolicyHistory() {
  return request<StrategyPolicy[]>('/api/engine/policy/history');
}

export function publishStrategyPolicy(policy: StrategyPolicyDraft) {
  return request<StrategyPolicy>('/api/engine/policy/publish', {
    method: 'POST',
    headers: adminHeaders(),
    body: JSON.stringify(policy)
  });
}

export function rollbackStrategyPolicy(version: string) {
  return request<StrategyPolicy>(`/api/engine/policy/rollback/${encodeURIComponent(version)}`, {
    method: 'POST',
    headers: adminHeaders()
  });
}

export function fetchRecommendation(query: RecommendQuery) {
  const params = new URLSearchParams({
    userId: query.userId,
    topN: String(query.topN),
    strategy: query.strategy
  });
  if (query.categoryId) {
    params.set('categoryId', String(query.categoryId));
  }
  return request<RecommendResult>(`/api/recommend?${params.toString()}`);
}

export function postRecommendation(query: RecommendQuery) {
  return request<RecommendResult>('/api/recommend', {
    method: 'POST',
    body: JSON.stringify(query)
  });
}

export function postBehavior(event: Partial<BehaviorEvent>) {
  return request<{ status: string; message: string; recentEvents: BehaviorEvent[] }>('/api/recommend/behavior', {
    method: 'POST',
    headers: adminHeaders(),
    body: JSON.stringify({
      ...event,
      timestamp: Date.now()
    })
  });
}

import axios from 'axios';
import type {
  RecommendResult,
  DashboardData,
  ProductList,
  Product,
} from '../types';
import { mockApi } from './mock';

const USE_MOCK = import.meta.env.VITE_USE_MOCK !== 'false' && true;

const apiClient = axios.create({
  baseURL: '/api',
  timeout: 10000,
  headers: { 'Content-Type': 'application/json' },
});

// ============================================================
// Recommendation API
// ============================================================
export async function getRecommendations(
  userId: string,
  topN: number = 10,
  strategy: string = 'hybrid',
  categoryId?: number
): Promise<RecommendResult> {
  if (USE_MOCK) {
    return mockApi.getRecommendations(userId, topN, strategy, categoryId);
  }
  const { data } = await apiClient.get('/recommend', {
    params: { userId, topN, strategy, categoryId },
  });
  return data;
}

export async function recordBehavior(
  userId: string,
  productId: number,
  action: number
): Promise<void> {
  if (USE_MOCK) {
    return mockApi.recordBehavior(userId, productId, action);
  }
  await apiClient.post('/recommend/behavior', { userId, productId, action });
}

// ============================================================
// Dashboard API
// ============================================================
export async function getDashboard(): Promise<DashboardData> {
  if (USE_MOCK) {
    return mockApi.getDashboard();
  }
  const { data } = await apiClient.get('/dashboard');
  return data;
}

// ============================================================
// Product API
// ============================================================
export async function getProducts(
  page: number = 1,
  size: number = 20,
  categoryId?: number,
  sortBy?: string
): Promise<ProductList> {
  if (USE_MOCK) {
    return mockApi.getProducts(page, size, categoryId, sortBy);
  }
  const { data } = await apiClient.get('/products', {
    params: { page, size, categoryId, sortBy },
  });
  return data;
}

export async function getProduct(id: number): Promise<Product> {
  if (USE_MOCK) {
    return mockApi.getProduct(id);
  }
  const { data } = await apiClient.get(`/products/${id}`);
  return data;
}

export async function searchProducts(keyword: string): Promise<ProductList> {
  if (USE_MOCK) {
    return mockApi.searchProducts(keyword);
  }
  const { data } = await apiClient.get('/products/search', {
    params: { keyword },
  });
  return data;
}

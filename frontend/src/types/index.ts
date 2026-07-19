export interface Product {
  productId: number;
  productName: string;
  categoryId: number;
  categoryName: string;
  price: number;
  color: string;
  origin: string;
  style: string;
  imageUrl?: string;
  hotScore: number;
  recommendScore: number;
  clickCount: number;
  collectCount: number;
  purchaseCount: number;
  reason?: string;
}

export interface UserProfile {
  userId: string;
  totalEvents: number;
  topColor: string;
  topOrigin: string;
  topStyle: string;
  colorScores: Record<string, number>;
  originScores: Record<string, number>;
  styleScores: Record<string, number>;
}

export interface RecommendResult {
  userId: string;
  strategy: string;
  hotProducts: Product[];
  collaborativeProducts: Product[];
  profileProducts: Product[];
  hybridProducts: Product[];
  timestamp: number;
  userProfile: UserProfile;
}

export interface DashboardData {
  totalEvents: number;
  eventsPerMinute: number;
  totalUsers: number;
  totalProducts: number;
  avgConversionRate: number;
  hotProducts: HotProductItem[];
  categoryStats: CategoryStat[];
  actionDistribution: ActionDistribution[];
  eventTrend: TimeSeriesPoint[];
  systemStatus: SystemStatus;
}

export interface HotProductItem {
  productId: number;
  productName: string;
  score: number;
  clickCount: number;
  collectCount: number;
  purchaseCount: number;
}

export interface CategoryStat {
  categoryId: number;
  categoryName: string;
  eventCount: number;
  uniqueUsers: number;
  conversionRate: number;
}

export interface ActionDistribution {
  action: string;
  label: string;
  count: number;
  percentage: number;
}

export interface TimeSeriesPoint {
  timestamp: number;
  count: number;
}

export interface SystemStatus {
  redisConnected: boolean;
  hbaseConnected: boolean;
  esConnected: boolean;
  kafkaConnected: boolean;
  version: string;
}

export interface ProductList {
  products: Product[];
  total: number;
  page: number;
  size: number;
  totalPages: number;
}

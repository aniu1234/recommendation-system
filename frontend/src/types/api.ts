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
  tags?: string[];
  channel?: string;
  hotScore: number;
  featureScore: number;
  modelScore: number;
  diversityScore: number;
  recommendScore: number;
  clickCount: number;
  collectCount: number;
  purchaseCount: number;
  reason: string;
  scoreBreakdown?: Record<string, number>;
  policyHits?: string[];
}

export interface Dashboard {
  totalEvents: number;
  eventsPerMinute: number;
  totalUsers: number;
  totalProducts: number;
  avgConversionRate: number;
  recommendationRequests: number;
  recommendationCacheHitRate: number;
  averageRecommendationLatencyMs: number;
  p95RecommendationLatencyMs: number;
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
  flinkConnected: boolean;
  vectorConnected: boolean;
  modelRegistryConnected: boolean;
  version: string;
}

export interface RecallChannel {
  name: string;
  code: string;
  size: number;
  weight: number;
  source: string;
  status: string;
}

export interface PipelineStage {
  order: number;
  name: string;
  engine: string;
  detail: string;
  inputSize: number;
  outputSize: number;
  costMs: number;
  status: string;
}

export interface RecommendResult {
  requestId: string;
  userId: string;
  scene: string;
  strategy: string;
  experimentId: string;
  policyVersion: string;
  modelVersion: string;
  latencyMs: number;
  hotProducts: Product[];
  collaborativeProducts: Product[];
  profileProducts: Product[];
  vectorProducts: Product[];
  hybridProducts: Product[];
  recallChannels: RecallChannel[];
  pipeline: PipelineStage[];
  timestamp: number;
  userProfile: Record<string, unknown>;
  runtimeContext: Record<string, unknown>;
  guardrails: Record<string, unknown>;
}

export interface StrategyPolicy {
  version: string;
  name: string;
  status: string;
  hotWeight: number;
  cfWeight: number;
  profileWeight: number;
  vectorWeight: number;
  businessBoost: number;
  explorationRate: number;
  diversityPenalty: number;
  maxPerCategory: number;
  filterInteracted: boolean;
  candidateMultiplier: number;
  cacheTtlSeconds: number;
  modelVersion: string;
  notes: string;
  updatedBy: string;
  updatedAt: number;
}

export type StrategyPolicyDraft = Omit<StrategyPolicy, 'version' | 'status' | 'updatedBy' | 'updatedAt'> & {
  operator?: string;
};

export interface EngineLayer {
  name: string;
  description: string;
  components: string[];
  status: string;
}

export interface AdapterStatus {
  name: string;
  role: string;
  mode: string;
  endpoint: string;
  healthy: boolean;
}

export interface Experiment {
  id: string;
  name: string;
  traffic: string;
  modelVersion: string;
  ctr: number;
  cvr: number;
  status: string;
}

export interface EngineOverview {
  layers: EngineLayer[];
  adapters: AdapterStatus[];
  experiments: Experiment[];
  featureSchema: Record<string, unknown>;
  modelRegistry: Record<string, unknown>;
  recentEvents: BehaviorEvent[];
}

export interface BehaviorEvent {
  eventId?: string;
  userId: string;
  productId: number;
  productName?: string;
  categoryName?: string;
  action: string;
  scene: string;
  timestamp: number;
}

export interface RecommendQuery {
  userId: string;
  scene: string;
  strategy: string;
  topN: number;
  categoryId?: number;
}

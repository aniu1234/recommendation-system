/**
 * Mock API - generates realistic data for standalone frontend demo.
 * When the backend is running, set VITE_USE_MOCK=false to use real API.
 */

import type {
  RecommendResult,
  DashboardData,
  ProductList,
  Product,
  UserProfile,
  HotProductItem,
  CategoryStat,
  ActionDistribution,
  TimeSeriesPoint,
  SystemStatus,
} from '../types';

const CATEGORIES = [
  { id: 1, name: 'Electronics' },
  { id: 2, name: 'Clothing' },
  { id: 3, name: 'Home' },
  { id: 4, name: 'Books' },
  { id: 5, name: 'Sports' },
  { id: 6, name: 'Beauty' },
];

const COLORS = ['red', 'blue', 'black', 'white', 'green', 'gold'];
const ORIGINS = ['china', 'japan', 'usa', 'germany', 'korea', 'italy'];
const STYLES = ['minimalist', 'classic', 'sport', 'luxury', 'casual', 'vintage'];
const AGE_GROUPS = ['18-25', '26-35', '36-45', '46+'];

// Seeded random for consistent mock data
let seed = 42;
function rand(): number {
  seed = (seed * 9301 + 49297) % 233280;
  return seed / 233280;
}
function randInt(min: number, max: number): number {
  return Math.floor(rand() * (max - min + 1)) + min;
}
function randChoice<T>(arr: T[]): T {
  return arr[Math.floor(rand() * arr.length)];
}

function generateProducts(count: number = 200): Product[] {
  seed = 42;
  const products: Product[] = [];
  for (let i = 1; i <= count; i++) {
    const cat = CATEGORIES[i % CATEGORIES.length];
    products.push({
      productId: i,
      productName: `${cat.name} Item ${i}`,
      categoryId: cat.id,
      categoryName: cat.name,
      price: Math.round(rand() * 900 + 100) * 100 / 100,
      color: randChoice(COLORS),
      origin: randChoice(ORIGINS),
      style: randChoice(STYLES),
      imageUrl: `https://picsum.photos/seed/product${i}/300/300`,
      hotScore: rand() * 1000,
      recommendScore: rand() * 1000,
      clickCount: randInt(100, 5000),
      collectCount: randInt(50, 2000),
      purchaseCount: randInt(10, 800),
    });
  }
  return products;
}

const ALL_PRODUCTS = generateProducts();

function generateUserProfile(userId: string): UserProfile {
  seed = userId.split('_')[1]?.charCodeAt(0) * 7 || 42;
  const colorScores: Record<string, number> = {};
  const originScores: Record<string, number> = {};
  const styleScores: Record<string, number> = {};

  COLORS.forEach(c => colorScores[c] = rand() * 10);
  ORIGINS.forEach(o => originScores[o] = rand() * 10);
  STYLES.forEach(s => styleScores[s] = rand() * 10);

  return {
    userId,
    totalEvents: randInt(50, 500),
    topColor: Object.entries(colorScores).sort((a, b) => b[1] - a[1])[0][0],
    topOrigin: Object.entries(originScores).sort((a, b) => b[1] - a[1])[0][0],
    topStyle: Object.entries(styleScores).sort((a, b) => b[1] - a[1])[0][0],
    colorScores,
    originScores,
    styleScores,
  };
}

function delay(ms: number = 300): Promise<void> {
  return new Promise(resolve => setTimeout(resolve, ms));
}

export const mockApi = {
  async getRecommendations(
    userId: string,
    topN: number = 10,
    _strategy: string = 'hybrid',
    categoryId?: number
  ): Promise<RecommendResult> {
    await delay(400);

    const profile = generateUserProfile(userId);

    let pool = [...ALL_PRODUCTS];
    if (categoryId) {
      pool = pool.filter(p => p.categoryId === categoryId);
    }

    // Hot products: sort by hotScore
    const hotProducts = [...pool]
      .sort((a, b) => b.hotScore - a.hotScore)
      .slice(0, topN)
      .map(p => ({
        ...p,
        recommendScore: p.hotScore,
        reason: `Trending #${pool.indexOf(p) + 1}`,
      }));

    // Collaborative filtering: pick products not in hot list
    const hotIds = new Set(hotProducts.map(p => p.productId));
    const cfPool = pool.filter(p => !hotIds.has(p.productId));
    const collaborativeProducts = cfPool
      .sort((a, b) => b.clickCount - a.clickCount)
      .slice(0, topN)
      .map(p => ({
        ...p,
        recommendScore: rand() * 100,
        reason: 'Users with similar taste also liked',
      }));

    // Profile-based: match user preferences
    const profilePool = pool.filter(p =>
      !hotIds.has(p.productId) &&
      !collaborativeProducts.some(c => c.productId === p.productId)
    );
    const profileProducts = profilePool
      .map(p => {
        let score = 0;
        if (p.color === profile.topColor) score += 30;
        if (p.origin === profile.topOrigin) score += 30;
        if (p.style === profile.topStyle) score += 40;
        return { ...p, recommendScore: score, reason: 'Matches your preferences' };
      })
      .sort((a, b) => b.recommendScore - a.recommendScore)
      .slice(0, topN);

    // Hybrid: re-rank hot products with profile weights
    const hybridProducts = hotProducts.map(p => {
      let profileBoost = 0;
      if (p.color === profile.topColor) profileBoost += 20;
      if (p.origin === profile.topOrigin) profileBoost += 20;
      if (p.style === profile.topStyle) profileBoost += 30;
      const hybridScore = p.hotScore * 0.4 + p.clickCount * 0.3 + profileBoost * 5;
      return {
        ...p,
        recommendScore: hybridScore,
        reason: profileBoost > 40
          ? 'Matches your taste, trending now'
          : profileBoost > 20
          ? 'Similar users like it'
          : 'Trending now',
      };
    }).sort((a, b) => b.recommendScore - a.recommendScore);

    return {
      userId,
      strategy: _strategy,
      hotProducts,
      collaborativeProducts,
      profileProducts,
      hybridProducts,
      timestamp: Date.now(),
      userProfile: profile as any,
    };
  },

  async getDashboard(): Promise<DashboardData> {
    await delay(300);

    const totalEvents = 158320 + randInt(0, 5000);
    const eventsPerMinute = 800 + randInt(0, 300);

    const hotProducts: HotProductItem[] = [...ALL_PRODUCTS]
      .sort((a, b) => b.hotScore - a.hotScore)
      .slice(0, 10)
      .map(p => ({
        productId: p.productId,
        productName: p.productName,
        score: p.hotScore,
        clickCount: p.clickCount,
        collectCount: p.collectCount,
        purchaseCount: p.purchaseCount,
      }));

    const categoryStats: CategoryStat[] = CATEGORIES.map(cat => {
      const products = ALL_PRODUCTS.filter(p => p.categoryId === cat.id);
      const eventCount = products.reduce((sum, p) => sum + p.clickCount + p.collectCount + p.purchaseCount, 0);
      return {
        categoryId: cat.id,
        categoryName: cat.name,
        eventCount,
        uniqueUsers: randInt(500, 3000),
        conversionRate: rand() * 0.15,
      };
    });

    const browseCount = randInt(40000, 60000);
    const clickCount = randInt(20000, 35000);
    const collectCount = randInt(8000, 15000);
    const purchaseCount = randInt(3000, 8000);
    const totalActions = browseCount + clickCount + collectCount + purchaseCount;

    const actionDistribution: ActionDistribution[] = [
      { action: 'browse', label: '浏览', count: browseCount, percentage: browseCount / totalActions },
      { action: 'click', label: '点击', count: clickCount, percentage: clickCount / totalActions },
      { action: 'collect', label: '收藏', count: collectCount, percentage: collectCount / totalActions },
      { action: 'purchase', label: '购买', count: purchaseCount, percentage: purchaseCount / totalActions },
    ];

    const now = Date.now();
    const eventTrend: TimeSeriesPoint[] = [];
    for (let i = 29; i >= 0; i--) {
      eventTrend.push({
        timestamp: now - i * 60000,
        count: 600 + Math.floor(rand() * 500),
      });
    }

    const systemStatus: SystemStatus = {
      redisConnected: true,
      hbaseConnected: true,
      esConnected: true,
      kafkaConnected: true,
      version: '2.0.0',
    };

    return {
      totalEvents,
      eventsPerMinute,
      totalUsers: 12580,
      totalProducts: 200,
      avgConversionRate: 0.085 + rand() * 0.02,
      hotProducts,
      categoryStats,
      actionDistribution,
      eventTrend,
      systemStatus,
    };
  },

  async getProducts(
    page: number = 1,
    size: number = 20,
    categoryId?: number,
    sortBy?: string
  ): Promise<ProductList> {
    await delay(200);

    let products = [...ALL_PRODUCTS];
    if (categoryId) {
      products = products.filter(p => p.categoryId === categoryId);
    }

    if (sortBy === 'hot') {
      products.sort((a, b) => b.hotScore - a.hotScore);
    } else if (sortBy === 'price_asc') {
      products.sort((a, b) => a.price - b.price);
    } else if (sortBy === 'price_desc') {
      products.sort((a, b) => b.price - a.price);
    }

    const total = products.length;
    const from = (page - 1) * size;
    const pageData = products.slice(from, from + size);

    return {
      products: pageData,
      total,
      page,
      size,
      totalPages: Math.ceil(total / size),
    };
  },

  async getProduct(id: number): Promise<Product> {
    await delay(200);
    return ALL_PRODUCTS.find(p => p.productId === id) || ALL_PRODUCTS[0];
  },

  async searchProducts(keyword: string): Promise<ProductList> {
    await delay(200);
    const lower = keyword.toLowerCase();
    const results = ALL_PRODUCTS.filter(p =>
      p.productName.toLowerCase().includes(lower) ||
      p.categoryName.toLowerCase().includes(lower) ||
      p.color.includes(lower) ||
      p.style.includes(lower)
    );
    return {
      products: results,
      total: results.length,
      page: 1,
      size: results.length,
      totalPages: 1,
    };
  },

  async recordBehavior(_userId: string, _productId: number, _action: number): Promise<void> {
    await delay(100);
  },
};

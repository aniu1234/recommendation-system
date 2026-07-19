package com.recommend.api.service;

import com.recommend.api.model.vo.DashboardVO;
import com.recommend.api.model.vo.ProductVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Dashboard service for the Ant Design console.
 */
@Service
public class DashboardService {

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private InfrastructureHealthService infrastructureHealthService;

    @Autowired
    private RecommendationMetricsService recommendationMetricsService;

    public DashboardVO getDashboard() {
        Map<String, Object> counters = engineDataService.getCounters();
        RecommendationMetricsService.Snapshot metrics = recommendationMetricsService.snapshot();
        return DashboardVO.builder()
                .totalEvents(((Number) counters.get("totalEvents")).longValue())
                .eventsPerMinute(((Number) counters.get("eventsPerMinute")).longValue())
                .totalUsers(((Number) counters.get("totalUsers")).longValue())
                .totalProducts(((Number) counters.get("totalProducts")).longValue())
                .avgConversionRate(((Number) counters.get("avgConversionRate")).doubleValue())
                .recommendationRequests(metrics.requestCount())
                .recommendationCacheHitRate(metrics.cacheHitRate())
                .averageRecommendationLatencyMs(metrics.averageLatencyMs())
                .p95RecommendationLatencyMs(metrics.p95LatencyMs())
                .hotProducts(getHotProductItems(8))
                .categoryStats(getCategoryStats())
                .actionDistribution(getActionDistribution())
                .eventTrend(getEventTrend())
                .systemStatus(getSystemStatus())
                .build();
    }

    private List<DashboardVO.HotProductItem> getHotProductItems(int count) {
        return engineDataService.getHotProducts(count, null).stream()
                .map(product -> DashboardVO.HotProductItem.builder()
                        .productId(product.getProductId())
                        .productName(product.getProductName())
                        .score(product.getHotScore())
                        .clickCount(product.getClickCount())
                        .collectCount(product.getCollectCount())
                        .purchaseCount(product.getPurchaseCount())
                        .build())
                .collect(Collectors.toList());
    }

    private List<DashboardVO.CategoryStat> getCategoryStats() {
        Map<Integer, List<ProductVO>> grouped = engineDataService.getCatalog().stream()
                .collect(Collectors.groupingBy(ProductVO::getCategoryId, LinkedHashMap::new, Collectors.toList()));

        return grouped.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> {
                    List<ProductVO> products = entry.getValue();
                    EngineDataService.RuntimeCategoryStats stats = engineDataService.getCategoryRuntimeStats(entry.getKey());
                    long events = stats.eventCount();
                    long purchases = stats.purchaseCount();
                    String categoryName = products.isEmpty() ? "Unknown" : products.get(0).getCategoryName();
                    return DashboardVO.CategoryStat.builder()
                            .categoryId(entry.getKey())
                            .categoryName(categoryName)
                            .eventCount(events)
                            .uniqueUsers(stats.uniqueUsers())
                            .conversionRate(events == 0 ? 0 : (double) purchases / events)
                            .build();
                })
                .sorted(Comparator.comparingLong(DashboardVO.CategoryStat::getEventCount).reversed())
                .collect(Collectors.toList());
    }

    private List<DashboardVO.ActionDistribution> getActionDistribution() {
        Map<String, Long> counts = engineDataService.getActionCounts();

        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return List.of(
                action("browse", "浏览", counts.getOrDefault("browse", 0L), total),
                action("click", "点击", counts.getOrDefault("click", 0L), total),
                action("recommend_click", "推荐点击", counts.getOrDefault("recommend_click", 0L), total),
                action("collect", "收藏", counts.getOrDefault("collect", 0L), total),
                action("purchase", "购买", counts.getOrDefault("purchase", 0L), total),
                action("dislike", "不感兴趣", counts.getOrDefault("dislike", 0L), total)
        );
    }

    private DashboardVO.ActionDistribution action(String action, String label, long count, long total) {
        return DashboardVO.ActionDistribution.builder()
                .action(action)
                .label(label)
                .count(count)
                .percentage(total == 0 ? 0 : (double) count / total)
                .build();
    }

    private List<DashboardVO.TimeSeriesPoint> getEventTrend() {
        return engineDataService.getEventTrend(30).entrySet().stream()
                .map(entry -> DashboardVO.TimeSeriesPoint.builder()
                        .timestamp(entry.getKey())
                        .count(entry.getValue())
                        .build())
                .toList();
    }

    private DashboardVO.SystemStatus getSystemStatus() {
        InfrastructureHealthService.HealthSnapshot health = infrastructureHealthService.snapshot();

        return DashboardVO.SystemStatus.builder()
                .redisConnected(health.redis())
                .hbaseConnected(health.hbase())
                .esConnected(health.elasticsearch())
                .kafkaConnected(health.kafka())
                .flinkConnected(health.flink())
                .vectorConnected(false)
                .modelRegistryConnected(false)
                .version("2.0.0-product-demo")
                .build();
    }
}

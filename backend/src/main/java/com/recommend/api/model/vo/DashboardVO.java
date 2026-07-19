package com.recommend.api.model.vo;

import lombok.Data;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

/**
 * Dashboard data VO for admin monitoring page.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardVO {
    private long totalEvents;
    private long eventsPerMinute;
    private long totalUsers;
    private long totalProducts;
    private double avgConversionRate;
    private long recommendationRequests;
    private double recommendationCacheHitRate;
    private double averageRecommendationLatencyMs;
    private long p95RecommendationLatencyMs;
    private List<HotProductItem> hotProducts;
    private List<CategoryStat> categoryStats;
    private List<ActionDistribution> actionDistribution;
    private List<TimeSeriesPoint> eventTrend;
    private SystemStatus systemStatus;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HotProductItem {
        private int productId;
        private String productName;
        private double score;
        private long clickCount;
        private long collectCount;
        private long purchaseCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CategoryStat {
        private int categoryId;
        private String categoryName;
        private long eventCount;
        private long uniqueUsers;
        private double conversionRate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActionDistribution {
        private String action;
        private String label;
        private long count;
        private double percentage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TimeSeriesPoint {
        private long timestamp;
        private long count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SystemStatus {
        private boolean redisConnected;
        private boolean hbaseConnected;
        private boolean esConnected;
        private boolean kafkaConnected;
        private boolean flinkConnected;
        private boolean vectorConnected;
        private boolean modelRegistryConnected;
        private String version;
    }
}

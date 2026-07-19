package com.recommend.api.service;

import com.recommend.api.model.vo.EngineOverviewVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Builds the product-console view of architecture components and runtime state.
 */
@Service
public class EngineOverviewService {

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private InfrastructureHealthService infrastructureHealthService;

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String kafkaServers;

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Value("${hbase.zookeeper.quorum:localhost}")
    private String hbaseQuorum;

    @Value("${recommendation.infra.kafka.enabled:false}")
    private boolean kafkaEnabled;

    @Value("${recommendation.infra.redis.enabled:false}")
    private boolean redisEnabled;

    @Value("${recommendation.infra.hbase.enabled:false}")
    private boolean hbaseEnabled;

    public EngineOverviewVO overview() {
        return EngineOverviewVO.builder()
                .layers(layers())
                .adapters(adapters())
                .experiments(experiments())
                .featureSchema(engineDataService.getFeatureSchema())
                .modelRegistry(engineDataService.getModelRegistry())
                .recentEvents(engineDataService.getRecentEvents())
                .build();
    }

    private List<EngineOverviewVO.Layer> layers() {
        InfrastructureHealthService.HealthSnapshot health = infrastructureHealthService.snapshot();
        return List.of(
                layer("数据入口", "行为 API、前端模拟和数据模拟器形成示例事件流", "demo", "Behavior API", "Simulator", "Kafka Producer"),
                layer("事件总线", "Kafka topic 承载曝光、点击、收藏、购买事件", health.kafka() ? "online" : "local-fallback", "Kafka", "Topic: user-behavior"),
                layer("Flink 实时计算层", "实时画像、热榜、行为历史、日志聚合", health.flink() ? "online" : "offline", "Flink Job", "HotProductFunction", "UserProfileFunction"),
                layer("特征与画像存储", "Redis 热榜、HBase 用户画像", health.hbase() ? "online" : "memory-fallback", "Redis", "HBase"),
                layer("在线推荐引擎", "实验路由、多路召回、融合、精排和重排", "online", "Recall", "Ranker", "Reranker"),
                layer("反馈与治理", "演示指标与策略版本", "demo", "Metrics", "Experiment Board")
        );
    }

    private EngineOverviewVO.Layer layer(String name, String description, String status, String... components) {
        return EngineOverviewVO.Layer.builder()
                .name(name)
                .description(description)
                .status(status)
                .components(List.of(components))
                .build();
    }

    private List<EngineOverviewVO.AdapterStatus> adapters() {
        InfrastructureHealthService.HealthSnapshot health = infrastructureHealthService.snapshot();
        return List.of(
                adapter("Kafka", "事件总线", kafkaEnabled ? "native" : "disabled", kafkaServers, health.kafka()),
                adapter("Flink", "实时画像与热榜", kafkaEnabled ? "streaming" : "disabled", "flink-jobs module", health.flink()),
                adapter("Redis", "热榜与行为历史", redisEnabled ? "native" : "memory-fallback", redisHost + ":" + redisPort, health.redis()),
                adapter("HBase", "用户/商品画像", hbaseEnabled ? "native" : "memory-fallback", hbaseQuorum, health.hbase()),
                adapter("Vector Similarity", "内存向量遍历", "embedded-demo", "in-process", true),
                adapter("Rule Ranker", "规则加权排序", "embedded-demo", "in-process", true)
        );
    }

    private EngineOverviewVO.AdapterStatus adapter(String name, String role, String mode, String endpoint, boolean healthy) {
        return EngineOverviewVO.AdapterStatus.builder()
                .name(name)
                .role(role)
                .mode(mode)
                .endpoint(endpoint)
                .healthy(healthy)
                .build();
    }

    private List<EngineOverviewVO.Experiment> experiments() {
        return List.of(
                experiment("exp-home-feed-202607-A", "热度增强基线", "demo 50%", "weighted-ranker-demo-v1", 0.128, 0.087, "simulated"),
                experiment("exp-home-feed-202607-B", "向量召回增强", "demo 50%", "weighted-ranker-demo-v1", 0.136, 0.092, "simulated")
        );
    }

    private EngineOverviewVO.Experiment experiment(String id, String name, String traffic,
                                                   String modelVersion, double ctr, double cvr, String status) {
        return EngineOverviewVO.Experiment.builder()
                .id(id)
                .name(name)
                .traffic(traffic)
                .modelVersion(modelVersion)
                .ctr(ctr)
                .cvr(cvr)
                .status(status)
                .build();
    }
}

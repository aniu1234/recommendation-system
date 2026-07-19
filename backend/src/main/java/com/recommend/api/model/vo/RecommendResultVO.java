package com.recommend.api.model.vo;

import lombok.Data;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

/**
 * Recommendation result VO - returned to frontend.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecommendResultVO {
    private String requestId;
    private String userId;
    private String scene;
    private String strategy;
    private String experimentId;
    private String policyVersion;
    private String modelVersion;
    private long latencyMs;
    private List<ProductVO> hotProducts;
    private List<ProductVO> collaborativeProducts;
    private List<ProductVO> profileProducts;
    private List<ProductVO> vectorProducts;
    private List<ProductVO> hybridProducts;
    private List<RecallChannel> recallChannels;
    private List<PipelineStage> pipeline;
    private long timestamp;
    private Map<String, Object> userProfile;
    private Map<String, Object> runtimeContext;
    private Map<String, Object> guardrails;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecallChannel {
        private String name;
        private String code;
        private int size;
        private double weight;
        private String source;
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PipelineStage {
        private int order;
        private String name;
        private String engine;
        private String detail;
        private int inputSize;
        private int outputSize;
        private long costMs;
        private String status;
    }
}

package com.recommend.api.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Product-level overview for the recommendation engine console.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EngineOverviewVO {
    private List<Layer> layers;
    private List<AdapterStatus> adapters;
    private List<Experiment> experiments;
    private Map<String, Object> featureSchema;
    private Map<String, Object> modelRegistry;
    private List<Map<String, Object>> recentEvents;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Layer {
        private String name;
        private String description;
        private List<String> components;
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdapterStatus {
        private String name;
        private String role;
        private String mode;
        private String endpoint;
        private boolean healthy;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Experiment {
        private String id;
        private String name;
        private String traffic;
        private String modelVersion;
        private double ctr;
        private double cvr;
        private String status;
    }
}

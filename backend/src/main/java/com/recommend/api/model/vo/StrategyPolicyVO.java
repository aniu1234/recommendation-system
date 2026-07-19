package com.recommend.api.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Versioned online recommendation policy.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StrategyPolicyVO {
    private String version;
    private String name;
    private String status;
    private double hotWeight;
    private double cfWeight;
    private double profileWeight;
    private double vectorWeight;
    private double businessBoost;
    private double explorationRate;
    private double diversityPenalty;
    private int maxPerCategory;
    private boolean filterInteracted;
    private int candidateMultiplier;
    private int cacheTtlSeconds;
    private String modelVersion;
    private String notes;
    private String updatedBy;
    private long updatedAt;
}

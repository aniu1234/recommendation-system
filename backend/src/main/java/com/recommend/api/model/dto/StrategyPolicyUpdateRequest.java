package com.recommend.api.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Editable recommendation policy fields exposed by the strategy console.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StrategyPolicyUpdateRequest {
    private String name;
    private Double hotWeight;
    private Double cfWeight;
    private Double profileWeight;
    private Double vectorWeight;
    private Double businessBoost;
    private Double explorationRate;
    private Double diversityPenalty;
    private Integer maxPerCategory;
    private Boolean filterInteracted;
    private Integer candidateMultiplier;
    private Integer cacheTtlSeconds;
    private String modelVersion;
    private String notes;
    private String operator;
}

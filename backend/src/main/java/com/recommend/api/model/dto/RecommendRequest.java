package com.recommend.api.model.dto;

import lombok.Data;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Recommendation request DTO.
 */
@Data
public class RecommendRequest {
    @Size(max = 128)
    @Pattern(regexp = "[A-Za-z0-9_.-]+")
    private String userId;
    @Positive
    private Integer categoryId;   // optional: filter by category
    @Min(1)
    @Max(50)
    private Integer topN = 10;    // number of products to return
    @Pattern(regexp = "hot|collaborative|cf|profile|vector|hybrid")
    private String strategy;      // "hot", "collaborative", "profile", "hybrid" (default)
    @Size(max = 64)
    @Pattern(regexp = "[A-Za-z0-9_.-]+")
    private String scene = "home-feed";
}

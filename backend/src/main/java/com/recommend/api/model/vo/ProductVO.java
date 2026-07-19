package com.recommend.api.model.vo;

import lombok.Data;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

/**
 * Product VO returned to frontend.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductVO {
    private int productId;
    private String productName;
    private int categoryId;
    private String categoryName;
    private double price;
    private String color;
    private String origin;
    private String style;
    private String imageUrl;
    private List<String> tags;
    private String channel;
    private double hotScore;
    private double featureScore;
    private double modelScore;
    private double diversityScore;
    private double recommendScore;
    private long clickCount;
    private long collectCount;
    private long purchaseCount;
    private String reason;
    private Map<String, Double> scoreBreakdown;
    private List<String> policyHits;
}

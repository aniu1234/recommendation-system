package com.recommend.flink.model;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Product profile computed from user behavior events.
 * Tracks two dimensions:
 *   - Age group preference (18-25, 26-35, 36-45, 46+)
 *   - Gender preference (male, female)
 */
public class ProductProfile implements Serializable {

    private int productId;
    private Map<String, Double> ageGroupScores = new HashMap<>();
    private Map<String, Double> genderScores = new HashMap<>();
    private long clickCount = 0;
    private long collectCount = 0;
    private long purchaseCount = 0;
    private double hotScore = 0.0;
    private long lastUpdated;

    public ProductProfile() {}

    public ProductProfile(int productId) {
        this.productId = productId;
    }

    /**
     * Update product profile based on a behavior event.
     */
    public void update(UserBehaviorEvent event) {
        double weight = switch (event.getAction()) {
            case "browse" -> 1.0;
            case "click" -> { clickCount++; yield 2.0; }
            case "collect" -> { collectCount++; yield 5.0; }
            case "purchase" -> { purchaseCount++; yield 10.0; }
            case "recommend_click" -> 3.0;
            case "dislike" -> -6.0;
            default -> 0.0;
        };

        if (event.getAgeGroup() != null) {
            ageGroupScores.merge(event.getAgeGroup(), weight, Double::sum);
        }
        if (event.getGender() != null) {
            genderScores.merge(event.getGender(), weight, Double::sum);
        }

        // Hot score formula: clicks*1 + collects*5 + purchases*10
        hotScore = clickCount * 1.0 + collectCount * 5.0 + purchaseCount * 10.0;

        lastUpdated = System.currentTimeMillis();
    }

    public String getTopAgeGroup() {
        return ageGroupScores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("unknown");
    }

    public String getTopGender() {
        return genderScores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("unknown");
    }

    // --- Getters and Setters ---

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public Map<String, Double> getAgeGroupScores() { return ageGroupScores; }
    public void setAgeGroupScores(Map<String, Double> ageGroupScores) { this.ageGroupScores = ageGroupScores; }

    public Map<String, Double> getGenderScores() { return genderScores; }
    public void setGenderScores(Map<String, Double> genderScores) { this.genderScores = genderScores; }

    public long getClickCount() { return clickCount; }
    public void setClickCount(long clickCount) { this.clickCount = clickCount; }

    public long getCollectCount() { return collectCount; }
    public void setCollectCount(long collectCount) { this.collectCount = collectCount; }

    public long getPurchaseCount() { return purchaseCount; }
    public void setPurchaseCount(long purchaseCount) { this.purchaseCount = purchaseCount; }

    public double getHotScore() { return hotScore; }
    public void setHotScore(double hotScore) { this.hotScore = hotScore; }

    public long getLastUpdated() { return lastUpdated; }
    public void setLastUpdated(long lastUpdated) { this.lastUpdated = lastUpdated; }
}

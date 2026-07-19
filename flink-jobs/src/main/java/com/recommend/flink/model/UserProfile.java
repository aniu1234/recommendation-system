package com.recommend.flink.model;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * User profile computed from behavior events.
 * Tracks user preferences across three dimensions:
 *   - Color preference (red, blue, black, white, etc.)
 *   - Origin preference (domestic, imported, etc.)
 *   - Style preference (casual, formal, sport, etc.)
 */
public class UserProfile implements Serializable {

    private String userId;
    private Map<String, Double> colorPreferences = new HashMap<>();
    private Map<String, Double> originPreferences = new HashMap<>();
    private Map<String, Double> stylePreferences = new HashMap<>();
    private int totalEvents = 0;
    private long lastUpdated;

    public UserProfile() {}

    public UserProfile(String userId) {
        this.userId = userId;
    }

    /**
     * Update profile based on a behavior event.
     * Weight: browse=1.0, click=2.0, collect=5.0, purchase=10.0
     */
    public void update(UserBehaviorEvent event) {
        double weight = switch (event.getAction()) {
            case "browse" -> 1.0;
            case "click" -> 2.0;
            case "collect" -> 5.0;
            case "purchase" -> 10.0;
            case "recommend_click" -> 3.0;
            case "dislike" -> -6.0;
            default -> 0.0;
        };

        if (event.getColor() != null) {
            colorPreferences.merge(event.getColor(), weight, Double::sum);
        }
        if (event.getOrigin() != null) {
            originPreferences.merge(event.getOrigin(), weight, Double::sum);
        }
        if (event.getStyle() != null) {
            stylePreferences.merge(event.getStyle(), weight, Double::sum);
        }

        totalEvents++;
        lastUpdated = System.currentTimeMillis();
    }

    /**
     * Get top color preference.
     */
    public String getTopColor() {
        return getTopKey(colorPreferences);
    }

    /**
     * Get top origin preference.
     */
    public String getTopOrigin() {
        return getTopKey(originPreferences);
    }

    /**
     * Get top style preference.
     */
    public String getTopStyle() {
        return getTopKey(stylePreferences);
    }

    private String getTopKey(Map<String, Double> map) {
        if (map == null || map.isEmpty()) return "unknown";
        return map.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("unknown");
    }

    // --- Getters and Setters ---

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public Map<String, Double> getColorPreferences() { return colorPreferences; }
    public void setColorPreferences(Map<String, Double> colorPreferences) { this.colorPreferences = colorPreferences; }

    public Map<String, Double> getOriginPreferences() { return originPreferences; }
    public void setOriginPreferences(Map<String, Double> originPreferences) { this.originPreferences = originPreferences; }

    public Map<String, Double> getStylePreferences() { return stylePreferences; }
    public void setStylePreferences(Map<String, Double> stylePreferences) { this.stylePreferences = stylePreferences; }

    public int getTotalEvents() { return totalEvents; }
    public void setTotalEvents(int totalEvents) { this.totalEvents = totalEvents; }

    public long getLastUpdated() { return lastUpdated; }
    public void setLastUpdated(long lastUpdated) { this.lastUpdated = lastUpdated; }
}

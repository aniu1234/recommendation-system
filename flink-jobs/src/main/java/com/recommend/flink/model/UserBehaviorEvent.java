package com.recommend.flink.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

/**
 * User behavior event from Kafka.
 * This is the core event that drives the entire recommendation pipeline.
 *
 * Actions:
 *   browse, click, collect, purchase, dislike, recommend_click
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserBehaviorEvent implements Serializable {

    @JsonProperty("eventId")
    private String eventId;

    @JsonProperty("userId")
    private String userId;

    @JsonProperty("productId")
    private int productId;

    @JsonProperty("categoryId")
    private int categoryId;

    @JsonProperty("action")
    private String action;

    @JsonProperty("timestamp")
    private long timestamp;

    @JsonProperty("color")
    private String color;

    @JsonProperty("origin")
    private String origin;

    @JsonProperty("style")
    private String style;

    @JsonProperty("ageGroup")
    private String ageGroup;

    @JsonProperty("gender")
    private String gender;

    @JsonProperty("price")
    private double price;

    public UserBehaviorEvent() {}

    public UserBehaviorEvent(String userId, int productId, int categoryId, String action, long timestamp) {
        this.userId = userId;
        this.productId = productId;
        this.categoryId = categoryId;
        this.action = action;
        this.timestamp = timestamp;
    }

    // --- Getters and Setters ---

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public int getCategoryId() { return categoryId; }
    public void setCategoryId(int categoryId) { this.categoryId = categoryId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }

    public String getStyle() { return style; }
    public void setStyle(String style) { this.style = style; }

    public String getAgeGroup() { return ageGroup; }
    public void setAgeGroup(String ageGroup) { this.ageGroup = ageGroup; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }

    @Override
    public String toString() {
        return String.format("Event{user=%s, product=%d, action=%s, ts=%d}", userId, productId, action, timestamp);
    }
}

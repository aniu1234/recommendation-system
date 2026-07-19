package com.recommend.flink.model;

import java.io.Serializable;

/**
 * Hot product entry for the real-time ranking.
 */
public class HotProduct implements Serializable, Comparable<HotProduct> {

    private int productId;
    private int categoryId;
    private double score;
    private long windowEnd;

    public HotProduct() {}

    public HotProduct(int productId, int categoryId, double score, long windowEnd) {
        this.productId = productId;
        this.categoryId = categoryId;
        this.score = score;
        this.windowEnd = windowEnd;
    }

    @Override
    public int compareTo(HotProduct other) {
        // Descending order by score
        return Double.compare(other.score, this.score);
    }

    // --- Getters and Setters ---

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public int getCategoryId() { return categoryId; }
    public void setCategoryId(int categoryId) { this.categoryId = categoryId; }

    public double getScore() { return score; }
    public void setScore(double score) { this.score = score; }

    public long getWindowEnd() { return windowEnd; }
    public void setWindowEnd(long windowEnd) { this.windowEnd = windowEnd; }

    @Override
    public String toString() {
        return String.format("HotProduct{id=%d, cat=%d, score=%.2f}", productId, categoryId, score);
    }
}

package com.recommend.api.util;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Similarity computation utilities for recommendation engine.
 *
 * Implements:
 *   1. Cosine similarity for product profile vectors
 *   2. Collaborative filtering similarity (co-occurrence based)
 */
public class SimilarityUtil {

    /**
     * Compute cosine similarity between two vectors.
     *
     * cosine(A, B) = (A · B) / (||A|| * ||B||)
     *
     * @param vecA vector A as a map of dimension -> weight
     * @param vecB vector B as a map of dimension -> weight
     * @return similarity score in [0, 1]
     */
    public static double cosineSimilarity(Map<String, Double> vecA, Map<String, Double> vecB) {
        if (vecA == null || vecB == null || vecA.isEmpty() || vecB.isEmpty()) {
            return 0.0;
        }

        // Compute dot product
        double dotProduct = 0.0;
        for (String key : vecA.keySet()) {
            if (vecB.containsKey(key)) {
                dotProduct += vecA.get(key) * vecB.get(key);
            }
        }

        if (dotProduct == 0.0) return 0.0;

        // Compute magnitudes
        double magA = magnitude(vecA);
        double magB = magnitude(vecB);

        if (magA == 0.0 || magB == 0.0) return 0.0;

        return dotProduct / (magA * magB);
    }

    /**
     * Collaborative filtering similarity based on user co-occurrence.
     *
     * Uses the formula:
     *   sim(i, j) = |U(i) ∩ U(j)| / sqrt(|U(i)| * |U(j)|)
     *
     * where U(i) is the set of users who interacted with product i.
     *
     * @param usersA set of user IDs who interacted with product A
     * @param usersB set of user IDs who interacted with product B
     * @return similarity score in [0, 1]
     */
    public static double collaborativeFilteringSimilarity(Set<String> usersA, Set<String> usersB) {
        if (usersA == null || usersB == null || usersA.isEmpty() || usersB.isEmpty()) {
            return 0.0;
        }

        // Intersection
        Set<String> intersection = new HashSet<>(usersA);
        intersection.retainAll(usersB);

        if (intersection.isEmpty()) return 0.0;

        // Jaccard-like normalization with sqrt
        int sizeA = usersA.size();
        int sizeB = usersB.size();

        return (double) intersection.size() / Math.sqrt((double) sizeA * sizeB);
    }

    /**
     * Weighted hybrid score combining multiple recommendation signals.
     *
     * @param hotScore normalized hot score [0, 1]
     * @param cfScore collaborative filtering score [0, 1]
     * @param profileScore profile-based cosine similarity score [0, 1]
     * @param hotWeight weight for hot score
     * @param cfWeight weight for collaborative filtering
     * @param profileWeight weight for profile similarity
     * @return hybrid score
     */
    public static double hybridScore(double hotScore, double cfScore, double profileScore,
                                      double hotWeight, double cfWeight, double profileWeight) {
        double totalWeight = hotWeight + cfWeight + profileWeight;
        if (totalWeight == 0) return 0.0;

        return (hotScore * hotWeight + cfScore * cfWeight + profileScore * profileWeight) / totalWeight;
    }

    private static double magnitude(Map<String, Double> vector) {
        double sum = 0.0;
        for (double val : vector.values()) {
            sum += val * val;
        }
        return Math.sqrt(sum);
    }
}

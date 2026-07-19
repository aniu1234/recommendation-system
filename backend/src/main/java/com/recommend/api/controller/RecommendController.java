package com.recommend.api.controller;

import com.recommend.api.model.dto.BehaviorEventRequest;
import com.recommend.api.model.dto.RecommendRequest;
import com.recommend.api.model.vo.RecommendResultVO;
import com.recommend.api.service.EngineDataService;
import com.recommend.api.service.RecommendService;
import com.recommend.api.service.RecommendationCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;

import java.util.HashMap;
import java.util.Map;

/**
 * Recommendation REST API
 *
 * Endpoints:
 *   GET  /api/recommend?userId=xxx&topN=10     - Get hybrid recommendations
 *   POST /api/recommend                         - Get recommendations with full options
 *   GET  /api/recommend/hot?topN=10             - Get hot products only
 *   GET  /api/recommend/user/{userId}/profile   - Get user profile
 *   POST /api/recommend/behavior                - Record user behavior
 */
@RestController
@RequestMapping("/api/recommend")
@Validated
public class RecommendController {

    private static final Logger LOG = LoggerFactory.getLogger(RecommendController.class);

    @Autowired
    private RecommendService recommendService;

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private RecommendationCacheService recommendationCacheService;

    /**
     * Get recommendations for a user (simplified GET interface).
     */
    @GetMapping
    public ResponseEntity<RecommendResultVO> recommend(
            @RequestParam @Size(min = 1, max = 128) @Pattern(regexp = "[A-Za-z0-9_.-]+") String userId,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int topN,
            @RequestParam(required = false) @Positive Integer categoryId,
            @RequestParam(defaultValue = "hybrid")
            @Pattern(regexp = "hot|collaborative|cf|profile|vector|hybrid") String strategy) {

        RecommendRequest request = new RecommendRequest();
        request.setUserId(userId);
        request.setTopN(topN);
        request.setCategoryId(categoryId);
        request.setStrategy(strategy);

        LOG.info("GET recommend: userId={}, topN={}, strategy={}", userId, topN, strategy);
        return ResponseEntity.ok(recommendService.recommend(request));
    }

    /**
     * Get recommendations with full options (POST interface).
     */
    @PostMapping
    public ResponseEntity<RecommendResultVO> recommendPost(@Valid @RequestBody RecommendRequest request) {
        LOG.info("POST recommend: userId={}, strategy={}", request.getUserId(), request.getStrategy());
        return ResponseEntity.ok(recommendService.recommend(request));
    }

    /**
     * Get hot products list.
     */
    @GetMapping("/hot")
    public ResponseEntity<Map<String, Object>> getHotProducts(
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int topN,
            @RequestParam(required = false) @Positive Integer categoryId) {

        RecommendRequest request = new RecommendRequest();
        request.setUserId("anonymous");
        request.setTopN(topN);
        request.setCategoryId(categoryId);
        request.setStrategy("hot");

        RecommendResultVO result = recommendService.recommend(request);

        Map<String, Object> response = new HashMap<>();
        response.put("products", result.getHotProducts());
        response.put("timestamp", System.currentTimeMillis());

        return ResponseEntity.ok(response);
    }

    /**
     * Record a user behavior event.
     */
    @PostMapping("/behavior")
    public ResponseEntity<Map<String, Object>> recordBehavior(@Valid @RequestBody BehaviorEventRequest body) {
        engineDataService.recordBehavior(body);
        recommendationCacheService.invalidateUser(body.getUserId());

        Map<String, Object> response = new HashMap<>();
        response.put("status", "ok");
        response.put("message", "Behavior recorded and routed to the recommendation pipeline");
        response.put("recentEvents", engineDataService.getRecentEvents());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/user/{userId}/profile")
    public ResponseEntity<Map<String, Object>> userProfile(@PathVariable String userId) {
        if (userId == null || !userId.matches("[A-Za-z0-9_.-]{1,128}")) {
            throw new IllegalArgumentException("userId is required and must not exceed 128 characters");
        }
        return ResponseEntity.ok(engineDataService.getUserProfile(userId));
    }
}

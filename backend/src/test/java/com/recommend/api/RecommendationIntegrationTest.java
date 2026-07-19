package com.recommend.api;

import com.recommend.api.model.dto.BehaviorEventRequest;
import com.recommend.api.model.dto.RecommendRequest;
import com.recommend.api.model.vo.RecommendResultVO;
import com.recommend.api.service.EngineDataService;
import com.recommend.api.service.RecommendService;
import com.recommend.api.service.RecommendationMetricsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "recommendation.security.admin-enabled=false",
        "spring.data.redis.timeout=100ms"
})
@AutoConfigureMockMvc
class RecommendationIntegrationTest {

    @Autowired
    private RecommendService recommendService;

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private RecommendationMetricsService recommendationMetricsService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void hybridRecommendationRespectsCategoryFilter() {
        RecommendRequest request = new RecommendRequest();
        request.setUserId("category-filter-regression");
        request.setCategoryId(1);
        request.setTopN(20);
        request.setStrategy("hybrid");

        RecommendResultVO result = recommendService.recommend(request);

        assertThat(result.getHybridProducts()).hasSize(12);
        assertThat(result.getHybridProducts()).allMatch(product -> product.getCategoryId() == 1);
    }

    @Test
    void secondIdenticalRecommendationUsesPolicyAwareCache() {
        RecommendationMetricsService.Snapshot before = recommendationMetricsService.snapshot();
        RecommendRequest request = new RecommendRequest();
        request.setUserId("cache-regression");
        request.setTopN(8);
        request.setStrategy("hybrid");

        RecommendResultVO first = recommendService.recommend(request);
        RecommendResultVO second = recommendService.recommend(request);

        assertThat(second.getRequestId()).isNotEqualTo(first.getRequestId());
        assertThat(second.getPipeline()).singleElement()
                .satisfies(stage -> assertThat(stage.getName()).isEqualTo("结果缓存命中"));
        assertThat(second.getHybridProducts()).extracting(product -> product.getProductId())
                .containsExactlyElementsOf(first.getHybridProducts().stream().map(product -> product.getProductId()).toList());
        RecommendationMetricsService.Snapshot after = recommendationMetricsService.snapshot();
        assertThat(after.requestCount()).isEqualTo(before.requestCount() + 2);
        assertThat(after.cacheHitCount()).isEqualTo(before.cacheHitCount() + 1);
    }

    @Test
    void dislikeDoesNotBecomePositiveCollaborativeSignal() {
        BehaviorEventRequest request = behavior("negative-signal-regression", 1, "dislike");

        engineDataService.recordBehavior(request);

        assertThat(engineDataService.getUserProducts(request.getUserId())).contains(1);
        assertThat(engineDataService.getPositiveUserProducts(request.getUserId())).doesNotContain(1);
        assertThat(engineDataService.getProductUsers().get(1)).doesNotContain(request.getUserId());
    }

    @Test
    void unsupportedActionIsRejectedByServiceBoundary() {
        assertThatThrownBy(() -> engineDataService.recordBehavior(behavior("invalid-action-regression", 1, "hack")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported action");
    }

    @Test
    void recommendationClickUsesCanonicalEventContractAndRealCounters() {
        long before = ((Number) engineDataService.getCounters().get("totalEvents")).longValue();

        engineDataService.recordBehavior(behavior("recommend-click-regression", 2, "recommend_click"));

        assertThat(((Number) engineDataService.getCounters().get("totalEvents")).longValue()).isEqualTo(before + 1);
        assertThat(engineDataService.getActionCounts().get("recommend_click")).isPositive();
        assertThat(String.valueOf(engineDataService.getRecentEvents().get(0).get("eventId")))
                .startsWith("evt-");
    }

    @Test
    void invalidPaginationAndBehaviorReturnBadRequest() throws Exception {
        mockMvc.perform(get("/api/products").param("size", "0"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/recommend/behavior")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"u1\",\"productId\":1,\"action\":\"hack\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products").param("sortBy", "unknown"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products").param("page", String.valueOf(Integer.MAX_VALUE)))
                .andExpect(status().isOk());
    }

    @Test
    void futureEventTimestampIsRejected() {
        BehaviorEventRequest request = behavior("future-event-regression", 1, "click");
        request.setTimestamp(System.currentTimeMillis() + 60 * 60 * 1000L);

        assertThatThrownBy(() -> engineDataService.recordBehavior(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("timestamp");
    }

    @Test
    void productApisUseTheSameCatalog() throws Exception {
        mockMvc.perform(get("/api/products/100"))
                .andExpect(status().isNotFound());
    }

    @Test
    void requestIdIsPreservedAcrossHeaderPayloadAndErrors() throws Exception {
        mockMvc.perform(get("/api/recommend")
                        .header("X-Request-Id", "trace-regression-1")
                        .param("userId", "trace-user")
                        .param("topN", "4"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-regression-1"))
                .andExpect(jsonPath("$.requestId").value("trace-regression-1"));

        mockMvc.perform(get("/api/products")
                        .header("X-Request-Id", "trace-regression-2")
                        .param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Request-Id", "trace-regression-2"))
                .andExpect(jsonPath("$.requestId").value("trace-regression-2"));
    }

    private BehaviorEventRequest behavior(String userId, int productId, String action) {
        BehaviorEventRequest request = new BehaviorEventRequest();
        request.setUserId(userId);
        request.setProductId(productId);
        request.setAction(action);
        request.setScene("test");
        return request;
    }
}

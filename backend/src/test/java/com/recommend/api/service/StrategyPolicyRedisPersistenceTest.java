package com.recommend.api.service;

import com.recommend.api.model.dto.StrategyPolicyUpdateRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StrategyPolicyRedisPersistenceTest {

    private final Map<String, Object> redis = new ConcurrentHashMap<>();
    private RedisTemplate<String, Object> redisTemplate;
    private ValueOperations<String, Object> values;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(invocation -> redis.get(invocation.getArgument(0)));
        when(values.setIfAbsent(anyString(), any())).thenAnswer(invocation ->
                redis.putIfAbsent(invocation.getArgument(0), invocation.getArgument(1)) == null);
        when(values.setIfAbsent(anyString(), any(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        doAnswer(invocation -> {
            redis.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(values).set(anyString(), any());
        doAnswer(invocation -> {
            Map<String, Object> snapshot = invocation.getArgument(0);
            redis.putAll(snapshot);
            return null;
        }).when(values).multiSet(anyMap());
        when(values.increment(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            long next = ((Number) redis.getOrDefault(key, 0L)).longValue() + 1;
            redis.put(key, next);
            return next;
        });
    }

    @Test
    void policySurvivesRestartAndRefreshesAcrossInstances() {
        StrategyPolicyService first = service();
        assertThat(first.publish(request("shared-v2")).getVersion()).isEqualTo("POL-0002");

        StrategyPolicyService second = service();
        assertThat(second.getActivePolicy().getName()).isEqualTo("shared-v2");
        assertThat(second.publish(request("shared-v3")).getVersion()).isEqualTo("POL-0003");

        ReflectionTestUtils.setField(first, "nextRedisRefreshAt", 0L);
        assertThat(first.getActivePolicy().getVersion()).isEqualTo("POL-0003");
        assertThat(first.getHistory()).hasSize(3);
    }

    private StrategyPolicyService service() {
        StrategyPolicyService service = new StrategyPolicyService();
        ReflectionTestUtils.setField(service, "defaultHotWeight", 0.34);
        ReflectionTestUtils.setField(service, "defaultCfWeight", 0.24);
        ReflectionTestUtils.setField(service, "defaultProfileWeight", 0.26);
        ReflectionTestUtils.setField(service, "defaultVectorWeight", 0.16);
        ReflectionTestUtils.setField(service, "defaultCacheTtl", 300);
        ReflectionTestUtils.setField(service, "redisEnabled", true);
        ReflectionTestUtils.setField(service, "redisTemplate", redisTemplate);
        service.init();
        return service;
    }

    private StrategyPolicyUpdateRequest request(String name) {
        return StrategyPolicyUpdateRequest.builder()
                .name(name)
                .hotWeight(0.30)
                .cfWeight(0.20)
                .profileWeight(0.30)
                .vectorWeight(0.20)
                .businessBoost(0.08)
                .explorationRate(0.10)
                .diversityPenalty(0.25)
                .maxPerCategory(2)
                .filterInteracted(true)
                .candidateMultiplier(3)
                .cacheTtlSeconds(300)
                .modelVersion("ranker-test-v1")
                .operator("tester")
                .build();
    }
}

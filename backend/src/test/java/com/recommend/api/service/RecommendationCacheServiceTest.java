package com.recommend.api.service;

import com.recommend.api.model.vo.RecommendResultVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecommendationCacheServiceTest {

    private RecommendationCacheService service;
    private RedisTemplate<String, Object> redisTemplate;
    private ValueOperations<String, Object> valueOperations;
    private SetOperations<String, Object> setOperations;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        service = new RecommendationCacheService();
        redisTemplate = mock(RedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        setOperations = mock(SetOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        when(redisTemplate.getExpire(anyString(), eq(TimeUnit.SECONDS))).thenReturn(300L);
        ReflectionTestUtils.setField(service, "redisTemplate", redisTemplate);
    }

    @Test
    void redisModeDoesNotServeAnOlderInstanceLocalEntry() {
        String key = service.key("u1", "home", "hybrid", null, 10, "POL-0001");
        ReflectionTestUtils.setField(service, "redisEnabled", false);
        service.put("u1", key, result("local-old"), 300);

        ReflectionTestUtils.setField(service, "redisEnabled", true);
        when(valueOperations.get(key)).thenReturn(result("redis-new"));

        assertThat(service.get(key).getRequestId()).isEqualTo("redis-new");
    }

    @Test
    void redisMissDoesNotResurrectAnInstanceLocalEntry() {
        String key = service.key("u2", "home", "hybrid", null, 10, "POL-0001");
        ReflectionTestUtils.setField(service, "redisEnabled", false);
        service.put("u2", key, result("stale"), 300);

        ReflectionTestUtils.setField(service, "redisEnabled", true);
        when(valueOperations.get(key)).thenReturn(null);

        assertThat(service.get(key)).isNull();
    }

    @Test
    void redisFailureCanUseTheBoundedLocalFallback() {
        String key = service.key("u3", "home", "hybrid", null, 10, "POL-0001");
        ReflectionTestUtils.setField(service, "redisEnabled", true);
        doThrow(new IllegalStateException("redis down"))
                .when(valueOperations).set(eq(key), any(), anyLong(), eq(TimeUnit.SECONDS));
        service.put("u3", key, result("fallback"), 300);
        when(valueOperations.get(key)).thenThrow(new IllegalStateException("redis down"));

        assertThat(service.get(key).getRequestId()).isEqualTo("fallback");
    }

    private RecommendResultVO result(String requestId) {
        return RecommendResultVO.builder()
                .requestId(requestId)
                .userId("u")
                .timestamp(System.currentTimeMillis())
                .build();
    }
}

package com.recommend.api.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.recommend.api.model.vo.RecommendResultVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
public class RecommendationCacheService {

    private static final Logger LOG = LoggerFactory.getLogger(RecommendationCacheService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String KEY_PREFIX = "recommendation:result:";
    private static final String INDEX_PREFIX = "recommendation:index:";
    private static final int MAX_LOCAL_ENTRIES = 10_000;

    private final Map<String, CacheEntry> localCache = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private RedisTemplate<String, Object> redisTemplate;

    @Value("${recommendation.infra.redis.enabled:false}")
    private boolean redisEnabled;

    public String key(String userId, String scene, String strategy, Integer categoryId, int topN, String policyVersion) {
        return KEY_PREFIX + userId + ":" + scene + ":" + strategy + ":"
                + (categoryId == null ? "all" : categoryId) + ":" + topN + ":" + policyVersion;
    }

    public RecommendResultVO get(String key) {
        if (redisEnabled && redisTemplate != null) {
            try {
                Object value = redisTemplate.opsForValue().get(key);
                if (value != null) {
                    return MAPPER.convertValue(value, RecommendResultVO.class);
                }
                return null;
            } catch (Exception exception) {
                LOG.warn("Redis recommendation cache read failed; using local fallback: {}",
                        exception.getMessage());
            }
        }
        return getLocal(key);
    }

    public void put(String userId, String key, RecommendResultVO result, int ttlSeconds) {
        if (redisEnabled && redisTemplate != null) {
            try {
                String indexKey = INDEX_PREFIX + userId;
                redisTemplate.opsForValue().set(key, result, ttlSeconds, TimeUnit.SECONDS);
                redisTemplate.opsForSet().add(indexKey, key);
                Long indexTtl = redisTemplate.getExpire(indexKey, TimeUnit.SECONDS);
                if (indexTtl == null || indexTtl < ttlSeconds) {
                    redisTemplate.expire(indexKey, ttlSeconds, TimeUnit.SECONDS);
                }
                localCache.remove(key);
                return;
            } catch (Exception exception) {
                LOG.warn("Redis recommendation cache write failed; storing local fallback: {}",
                        exception.getMessage());
            }
        }
        putLocal(key, result, ttlSeconds);
    }

    public void invalidateUser(String userId) {
        String keyPrefix = KEY_PREFIX + userId + ":";
        localCache.keySet().removeIf(key -> key.startsWith(keyPrefix));
        if (redisEnabled && redisTemplate != null) {
            try {
                String indexKey = INDEX_PREFIX + userId;
                Set<Object> keys = redisTemplate.opsForSet().members(indexKey);
                if (keys != null && !keys.isEmpty()) {
                    redisTemplate.delete(keys.stream().map(String::valueOf).toList());
                }
                redisTemplate.delete(indexKey);
            } catch (Exception exception) {
                LOG.debug("Redis recommendation cache invalidation failed: {}", exception.getMessage());
            }
        }
    }

    private RecommendResultVO copy(RecommendResultVO result) {
        return MAPPER.convertValue(result, RecommendResultVO.class);
    }

    private RecommendResultVO getLocal(String key) {
        long now = System.currentTimeMillis();
        CacheEntry local = localCache.get(key);
        if (local == null) {
            return null;
        }
        if (local.expiresAt() > now) {
            return copy(local.result());
        }
        localCache.remove(key, local);
        return null;
    }

    private void putLocal(String key, RecommendResultVO result, int ttlSeconds) {
        trimLocalCache();
        localCache.put(key, new CacheEntry(copy(result),
                System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(ttlSeconds)));
    }

    private void trimLocalCache() {
        if (localCache.size() < MAX_LOCAL_ENTRIES) {
            return;
        }
        long now = System.currentTimeMillis();
        localCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
        int overflow = localCache.size() - MAX_LOCAL_ENTRIES + 1;
        if (overflow > 0) {
            localCache.keySet().stream().limit(overflow).toList().forEach(localCache::remove);
        }
    }

    private record CacheEntry(RecommendResultVO result, long expiresAt) {
    }
}

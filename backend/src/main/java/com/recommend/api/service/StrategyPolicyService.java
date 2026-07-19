package com.recommend.api.service;

import com.recommend.api.model.dto.StrategyPolicyUpdateRequest;
import com.recommend.api.model.vo.StrategyPolicyVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;

/**
 * Keeps immutable policy snapshots. Redis is the shared source of truth when
 * infrastructure mode is enabled; local state remains the standalone fallback.
 */
@Service
public class StrategyPolicyService {

    private static final Logger LOG = LoggerFactory.getLogger(StrategyPolicyService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_HISTORY = 20;
    private static final long REDIS_REFRESH_INTERVAL_MILLIS = 1_000;
    private static final String ACTIVE_KEY = "recommendation:policy:active";
    private static final String HISTORY_KEY = "recommendation:policy:history";
    private static final String REVISION_KEY = "recommendation:policy:revision";
    private static final String PUBLISH_LOCK_KEY = "recommendation:policy:publish-lock";
    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    @Value("${recommendation.hot-weight:0.34}")
    private double defaultHotWeight;

    @Value("${recommendation.cf-weight:0.24}")
    private double defaultCfWeight;

    @Value("${recommendation.profile-weight:0.26}")
    private double defaultProfileWeight;

    @Value("${recommendation.vector-weight:0.16}")
    private double defaultVectorWeight;

    @Value("${recommendation.cache-ttl:300}")
    private int defaultCacheTtl;

    @Value("${recommendation.infra.redis.enabled:false}")
    private boolean redisEnabled;

    @Autowired(required = false)
    private RedisTemplate<String, Object> redisTemplate;

    private final AtomicLong revision = new AtomicLong(1);
    private final List<StrategyPolicyVO> history = new ArrayList<>();
    private volatile StrategyPolicyVO activePolicy;
    private volatile long nextRedisRefreshAt;

    @PostConstruct
    public synchronized void init() {
        activePolicy = StrategyPolicyVO.builder()
                .version(formatVersion(revision.get()))
                .name("首页推荐默认策略")
                .status("active")
                .hotWeight(defaultHotWeight)
                .cfWeight(defaultCfWeight)
                .profileWeight(defaultProfileWeight)
                .vectorWeight(defaultVectorWeight)
                .businessBoost(0.06)
                .explorationRate(0.08)
                .diversityPenalty(0.22)
                .maxPerCategory(3)
                .filterInteracted(true)
                .candidateMultiplier(3)
                .cacheTtlSeconds(defaultCacheTtl)
                .modelVersion("weighted-ranker-demo-v1")
                .notes("兼顾画像相关性、实时热度和类目多样性的稳定基线")
                .updatedBy("system")
                .updatedAt(System.currentTimeMillis())
                .build();
        history.clear();
        history.add(copy(activePolicy));

        if (!redisEnabled || redisTemplate == null) {
            return;
        }
        try {
            if (!loadSnapshotFromRedis()) {
                Boolean initialized = redisTemplate.opsForValue().setIfAbsent(ACTIVE_KEY, copy(activePolicy));
                if (Boolean.TRUE.equals(initialized)) {
                    redisTemplate.opsForValue().set(HISTORY_KEY, List.of(copy(activePolicy)));
                    redisTemplate.opsForValue().setIfAbsent(REVISION_KEY, revision.get());
                } else {
                    loadSnapshotFromRedis();
                }
            }
            redisTemplate.opsForValue().setIfAbsent(REVISION_KEY, revision.get());
            nextRedisRefreshAt = System.currentTimeMillis() + REDIS_REFRESH_INTERVAL_MILLIS;
        } catch (DataAccessException | IllegalArgumentException exception) {
            LOG.warn("Redis policy initialization failed; using local defaults: {}", exception.getMessage());
        }
    }

    public StrategyPolicyVO getActivePolicy() {
        refreshFromRedisIfDue();
        synchronized (this) {
            return copy(activePolicy);
        }
    }

    public List<StrategyPolicyVO> getHistory() {
        refreshFromRedisIfDue();
        synchronized (this) {
            return history.stream()
                    .sorted(Comparator.comparingLong(StrategyPolicyVO::getUpdatedAt).reversed())
                    .map(this::copy)
                    .toList();
        }
    }

    public StrategyPolicyVO publish(StrategyPolicyUpdateRequest request) {
        validate(request);
        if (!redisEnabled) {
            synchronized (this) {
                return activate(request, revision.incrementAndGet());
            }
        }
        if (redisTemplate == null) {
            throw new PolicyStorageUnavailableException("Redis policy storage is not configured");
        }

        String lockToken = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = Boolean.TRUE.equals(redisTemplate.opsForValue()
                    .setIfAbsent(PUBLISH_LOCK_KEY, lockToken, 10, TimeUnit.SECONDS));
        } catch (DataAccessException exception) {
            throw storageUnavailable(exception);
        }
        if (!locked) {
            throw new ConcurrentPolicyUpdateException("Another policy update is in progress; retry shortly");
        }

        try {
            synchronized (this) {
                loadSnapshotFromRedis();
                long nextRevision = nextRedisRevision();
                StrategyPolicyVO previousActive = copy(activePolicy);
                List<StrategyPolicyVO> previousHistory = history.stream().map(this::copy).toList();
                StrategyPolicyVO next = activate(request, nextRevision);
                try {
                    persistSnapshot();
                    nextRedisRefreshAt = System.currentTimeMillis() + REDIS_REFRESH_INTERVAL_MILLIS;
                    return next;
                } catch (DataAccessException | IllegalArgumentException exception) {
                    activePolicy = previousActive;
                    history.clear();
                    previousHistory.forEach(item -> history.add(copy(item)));
                    throw storageUnavailable(exception);
                }
            }
        } catch (DataAccessException exception) {
            throw storageUnavailable(exception);
        } finally {
            releasePublishLock(lockToken);
        }
    }

    private StrategyPolicyVO activate(StrategyPolicyUpdateRequest request, long nextRevision) {
        archiveActive();

        StrategyPolicyVO next = StrategyPolicyVO.builder()
                .version(formatVersion(nextRevision))
                .name(request.getName().trim())
                .status("active")
                .hotWeight(request.getHotWeight())
                .cfWeight(request.getCfWeight())
                .profileWeight(request.getProfileWeight())
                .vectorWeight(request.getVectorWeight())
                .businessBoost(request.getBusinessBoost())
                .explorationRate(request.getExplorationRate())
                .diversityPenalty(request.getDiversityPenalty())
                .maxPerCategory(request.getMaxPerCategory())
                .filterInteracted(request.getFilterInteracted())
                .candidateMultiplier(request.getCandidateMultiplier())
                .cacheTtlSeconds(request.getCacheTtlSeconds())
                .modelVersion(request.getModelVersion().trim())
                .notes(textOrDefault(request.getNotes(), "策略中心发布"))
                .updatedBy(textOrDefault(request.getOperator(), "console-admin"))
                .updatedAt(System.currentTimeMillis())
                .build();
        activePolicy = next;
        history.add(copy(next));
        trimHistory();
        return copy(next);
    }

    public StrategyPolicyVO rollback(String version, String operator) {
        refreshFromRedisIfDue();
        StrategyPolicyVO target;
        synchronized (this) {
            target = history.stream()
                    .filter(item -> item.getVersion().equals(version))
                    .findFirst()
                    .map(this::copy)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown policy version: " + version));
        }

        StrategyPolicyUpdateRequest request = StrategyPolicyUpdateRequest.builder()
                .name(target.getName() + "（回滚）")
                .hotWeight(target.getHotWeight())
                .cfWeight(target.getCfWeight())
                .profileWeight(target.getProfileWeight())
                .vectorWeight(target.getVectorWeight())
                .businessBoost(target.getBusinessBoost())
                .explorationRate(target.getExplorationRate())
                .diversityPenalty(target.getDiversityPenalty())
                .maxPerCategory(target.getMaxPerCategory())
                .filterInteracted(target.isFilterInteracted())
                .candidateMultiplier(target.getCandidateMultiplier())
                .cacheTtlSeconds(target.getCacheTtlSeconds())
                .modelVersion(target.getModelVersion())
                .notes("从 " + version + " 回滚生成")
                .operator(textOrDefault(operator, "console-admin"))
                .build();
        return publish(request);
    }

    private void refreshFromRedisIfDue() {
        if (!redisEnabled || redisTemplate == null || System.currentTimeMillis() < nextRedisRefreshAt) {
            return;
        }
        synchronized (this) {
            long now = System.currentTimeMillis();
            if (now < nextRedisRefreshAt) {
                return;
            }
            try {
                loadSnapshotFromRedis();
            } catch (DataAccessException | IllegalArgumentException exception) {
                LOG.warn("Redis policy refresh failed; serving last known snapshot: {}", exception.getMessage());
            } finally {
                nextRedisRefreshAt = now + REDIS_REFRESH_INTERVAL_MILLIS;
            }
        }
    }

    private boolean loadSnapshotFromRedis() {
        Object storedActive = redisTemplate.opsForValue().get(ACTIVE_KEY);
        if (storedActive == null) {
            return false;
        }

        StrategyPolicyVO loadedActive = MAPPER.convertValue(storedActive, StrategyPolicyVO.class);
        Object storedHistory = redisTemplate.opsForValue().get(HISTORY_KEY);
        List<StrategyPolicyVO> loadedHistory = storedHistory == null
                ? new ArrayList<>()
                : new ArrayList<>(MAPPER.convertValue(storedHistory,
                        new TypeReference<List<StrategyPolicyVO>>() { }));
        loadedHistory.removeIf(item -> item == null || item.getVersion() == null);
        loadedHistory.forEach(item -> item.setStatus(
                item.getVersion().equals(loadedActive.getVersion()) ? "active" : "archived"));
        if (loadedHistory.stream().noneMatch(item -> item.getVersion().equals(loadedActive.getVersion()))) {
            loadedHistory.add(copy(loadedActive));
        }
        loadedActive.setStatus("active");
        activePolicy = copy(loadedActive);
        history.clear();
        loadedHistory.forEach(item -> history.add(copy(item)));
        trimHistory();
        revision.set(history.stream()
                .mapToLong(item -> parseVersion(item.getVersion()))
                .max()
                .orElse(parseVersion(activePolicy.getVersion())));
        return true;
    }

    private long nextRedisRevision() {
        Object storedRevision = redisTemplate.opsForValue().get(REVISION_KEY);
        long redisRevision = storedRevision instanceof Number number ? number.longValue() : 0L;
        long floor = Math.max(redisRevision, revision.get());
        if (redisRevision < floor) {
            redisTemplate.opsForValue().set(REVISION_KEY, floor);
        }
        Long next = redisTemplate.opsForValue().increment(REVISION_KEY);
        if (next == null) {
            throw new PolicyStorageUnavailableException("Redis did not return the next policy revision");
        }
        revision.set(next);
        return next;
    }

    private void persistSnapshot() {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put(ACTIVE_KEY, copy(activePolicy));
        snapshot.put(HISTORY_KEY, history.stream().map(this::copy).toList());
        redisTemplate.opsForValue().multiSet(snapshot);
    }

    private void releasePublishLock(String lockToken) {
        try {
            redisTemplate.execute(RELEASE_LOCK_SCRIPT, List.of(PUBLISH_LOCK_KEY), lockToken);
        } catch (RuntimeException exception) {
            LOG.warn("Redis policy publish lock release failed: {}", exception.getMessage());
        }
    }

    private PolicyStorageUnavailableException storageUnavailable(Exception exception) {
        return new PolicyStorageUnavailableException("Policy storage is temporarily unavailable", exception);
    }

    private void validate(StrategyPolicyUpdateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Policy body is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Policy name is required");
        }
        requireTextLength("name", request.getName(), 100);
        requireRange("hotWeight", request.getHotWeight(), 0, 1);
        requireRange("cfWeight", request.getCfWeight(), 0, 1);
        requireRange("profileWeight", request.getProfileWeight(), 0, 1);
        requireRange("vectorWeight", request.getVectorWeight(), 0, 1);
        double weightSum = request.getHotWeight() + request.getCfWeight()
                + request.getProfileWeight() + request.getVectorWeight();
        if (Math.abs(weightSum - 1.0) > 0.001) {
            throw new IllegalArgumentException("Recall weights must add up to 1.0");
        }
        requireRange("businessBoost", request.getBusinessBoost(), 0, 0.3);
        requireRange("explorationRate", request.getExplorationRate(), 0, 0.4);
        requireRange("diversityPenalty", request.getDiversityPenalty(), 0, 1);
        requireRange("maxPerCategory", request.getMaxPerCategory(), 1, 10);
        requireRange("candidateMultiplier", request.getCandidateMultiplier(), 2, 8);
        requireRange("cacheTtlSeconds", request.getCacheTtlSeconds(), 30, 3600);
        if (request.getFilterInteracted() == null) {
            throw new IllegalArgumentException("filterInteracted is required");
        }
        if (request.getModelVersion() == null || request.getModelVersion().isBlank()) {
            throw new IllegalArgumentException("modelVersion is required");
        }
        requireTextLength("modelVersion", request.getModelVersion(), 100);
        requireTextLength("notes", request.getNotes(), 1000);
        requireTextLength("operator", request.getOperator(), 100);
    }

    private void requireRange(String field, Number value, double min, double max) {
        double numeric = value == null ? Double.NaN : value.doubleValue();
        if (!Double.isFinite(numeric) || numeric < min || numeric > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
    }

    private void requireTextLength(String field, String value, int maxLength) {
        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException(field + " must not exceed " + maxLength + " characters");
        }
    }

    private void archiveActive() {
        for (int i = 0; i < history.size(); i++) {
            StrategyPolicyVO item = history.get(i);
            if (item.getVersion().equals(activePolicy.getVersion())) {
                StrategyPolicyVO archived = copy(item);
                archived.setStatus("archived");
                history.set(i, archived);
                break;
            }
        }
    }

    private void trimHistory() {
        while (history.size() > MAX_HISTORY) {
            history.remove(0);
        }
    }

    private StrategyPolicyVO copy(StrategyPolicyVO source) {
        return StrategyPolicyVO.builder()
                .version(source.getVersion())
                .name(source.getName())
                .status(source.getStatus())
                .hotWeight(source.getHotWeight())
                .cfWeight(source.getCfWeight())
                .profileWeight(source.getProfileWeight())
                .vectorWeight(source.getVectorWeight())
                .businessBoost(source.getBusinessBoost())
                .explorationRate(source.getExplorationRate())
                .diversityPenalty(source.getDiversityPenalty())
                .maxPerCategory(source.getMaxPerCategory())
                .filterInteracted(source.isFilterInteracted())
                .candidateMultiplier(source.getCandidateMultiplier())
                .cacheTtlSeconds(source.getCacheTtlSeconds())
                .modelVersion(source.getModelVersion())
                .notes(source.getNotes())
                .updatedBy(source.getUpdatedBy())
                .updatedAt(source.getUpdatedAt())
                .build();
    }

    private String formatVersion(long number) {
        return "POL-%04d".formatted(number);
    }

    private long parseVersion(String version) {
        if (version == null || !version.startsWith("POL-")) {
            return 0L;
        }
        try {
            return Long.parseLong(version.substring(4));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private String textOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}

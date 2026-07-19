package com.recommend.api.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.recommend.api.model.dto.BehaviorEventRequest;
import com.recommend.api.model.vo.ProductVO;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.Connection;
import org.apache.hadoop.hbase.client.Get;
import org.apache.hadoop.hbase.client.Result;
import org.apache.hadoop.hbase.client.ResultScanner;
import org.apache.hadoop.hbase.client.Scan;
import org.apache.hadoop.hbase.client.Table;
import org.apache.hadoop.hbase.util.Bytes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Local data facade for the product demo.
 *
 * In a deployed environment this class is the boundary toward Kafka, Redis,
 * HBase, Feature Store and Search. In local demo mode it keeps deterministic
 * in-memory data so the whole product flow can run without infrastructure.
 */
@Service
public class EngineDataService {

    private static final Logger LOG = LoggerFactory.getLogger(EngineDataService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<Integer, ProductVO> productCatalog = new ConcurrentHashMap<>();
    private final Map<Integer, Map<String, Double>> productProfiles = new ConcurrentHashMap<>();
    private final Map<Integer, Set<String>> productUsers = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Long>> userProducts = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Long>> userSuppressedProducts = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> userProfiles = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<Map<String, Object>> recentEvents = new ConcurrentLinkedDeque<>();
    private final AtomicLong totalEvents = new AtomicLong();
    private final Map<String, AtomicLong> actionCounts = new ConcurrentHashMap<>();
    private final Map<Integer, AtomicLong> categoryEventCounts = new ConcurrentHashMap<>();
    private final Map<Integer, AtomicLong> categoryPurchaseCounts = new ConcurrentHashMap<>();
    private final Map<Integer, Set<String>> categoryUsers = new ConcurrentHashMap<>();
    private final Set<String> activeUsers = ConcurrentHashMap.newKeySet();
    private final Map<Long, AtomicLong> minuteEventCounts = new ConcurrentHashMap<>();
    private final long applicationStartedAt = System.currentTimeMillis();

    @Autowired(required = false)
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired(required = false)
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired(required = false)
    private Connection hbaseConnection;

    @Value("${recommendation.infra.kafka.enabled:false}")
    private boolean kafkaEnabled;

    @Value("${recommendation.infra.redis.enabled:false}")
    private boolean redisEnabled;

    @Value("${recommendation.infra.hbase.enabled:false}")
    private boolean hbaseEnabled;

    @Value("${recommendation.cache-ttl:300}")
    private int cacheTtl;

    @Value("${recommendation.history-ttl-seconds:604800}")
    private long historyTtlSeconds;

    @Value("${recommendation.hot-list-ttl-seconds:7200}")
    private long hotListTtlSeconds;

    @PostConstruct
    public void init() {
        initializeCatalog();
        seedUserBehavior();
        LOG.info("EngineDataService initialized with {} products", productCatalog.size());
    }

    public Collection<ProductVO> getCatalog() {
        return productCatalog.values();
    }

    public ProductVO getProduct(int productId) {
        return productCatalog.get(productId);
    }

    public Map<Integer, Map<String, Double>> getProductProfiles() {
        return productProfiles;
    }

    public Set<Integer> getUserProducts(String userId) {
        Set<Integer> products = new HashSet<>(getPositiveUserProducts(userId));
        products.addAll(getSuppressedUserProducts(userId));
        return products;
    }

    public Set<Integer> getPositiveUserProducts(String userId) {
        long cutoff = System.currentTimeMillis() - TimeUnit.SECONDS.toMillis(historyTtlSeconds);
        Map<Integer, Long> fromMemory = userProducts.get(userId);
        if (fromMemory != null) {
            fromMemory.entrySet().removeIf(entry -> entry.getValue() < cutoff);
            if (!fromMemory.isEmpty()) {
                return new HashSet<>(fromMemory.keySet());
            }
        }

        if (redisEnabled && redisTemplate != null) {
            try {
                Set<Object> values = redisTemplate.opsForZSet()
                        .rangeByScore("user:products:" + userId, cutoff, Double.POSITIVE_INFINITY);
                if (values != null && !values.isEmpty()) {
                    return values.stream()
                            .map(String::valueOf)
                            .map(Integer::parseInt)
                            .collect(Collectors.toSet());
                }
            } catch (Exception e) {
                LOG.debug("Redis user product read failed, using memory fallback: {}", e.getMessage());
            }
        }
        Set<Integer> fromHBase = readUserProductsFromHBase(userId);
        if (!fromHBase.isEmpty()) {
            Map<Integer, Long> local = userProducts.computeIfAbsent(userId, key -> new ConcurrentHashMap<>());
            long now = System.currentTimeMillis();
            fromHBase.forEach(productId -> local.put(productId, now));
            return fromHBase;
        }
        return Collections.emptySet();
    }

    private Set<Integer> getSuppressedUserProducts(String userId) {
        long cutoff = System.currentTimeMillis() - TimeUnit.SECONDS.toMillis(historyTtlSeconds);
        Map<Integer, Long> fromMemory = userSuppressedProducts.get(userId);
        Set<Integer> products = new HashSet<>();
        if (fromMemory != null) {
            fromMemory.entrySet().removeIf(entry -> entry.getValue() < cutoff);
            products.addAll(fromMemory.keySet());
        }
        if (redisEnabled && redisTemplate != null) {
            try {
                Set<Object> values = redisTemplate.opsForZSet()
                        .rangeByScore("user:suppressed:" + userId, cutoff, Double.POSITIVE_INFINITY);
                if (values != null) {
                    values.stream().map(String::valueOf).map(Integer::parseInt).forEach(products::add);
                }
            } catch (Exception e) {
                LOG.debug("Redis suppressed product read failed, using memory fallback: {}", e.getMessage());
            }
        }
        return products;
    }

    public Map<String, Object> getUserProfile(String userId) {
        Map<String, Object> cached = userProfiles.get(userId);
        if (cached != null) {
            synchronized (cached) {
                return deepCopyProfile(cached);
            }
        }

        if (redisEnabled && redisTemplate != null) {
            try {
                Object value = redisTemplate.opsForValue().get("user:profile:" + userId);
                if (value != null) {
                    Map<String, Object> profile = MAPPER.convertValue(value, Map.class);
                    userProfiles.put(userId, profile);
                    return deepCopyProfile(profile);
                }
            } catch (Exception e) {
                LOG.debug("Redis user profile read failed, using generated profile: {}", e.getMessage());
            }
        }

        Map<String, Object> fromHBase = readUserProfileFromHBase(userId);
        if (!fromHBase.isEmpty()) {
            userProfiles.put(userId, fromHBase);
            return deepCopyProfile(fromHBase);
        }

        Map<String, Object> generated = generateProfile(userId);
        userProfiles.put(userId, generated);
        return deepCopyProfile(generated);
    }

    public List<ProductVO> getHotProducts(int topN, Integer categoryId) {
        List<ProductVO> fromRedis = readHotProductsFromRedis(topN, categoryId);
        if (!fromRedis.isEmpty()) {
            return fromRedis;
        }

        return productCatalog.values().stream()
                .filter(p -> categoryId == null || p.getCategoryId() == categoryId)
                .sorted(Comparator.comparingDouble(ProductVO::getHotScore).reversed())
                .limit(topN)
                .collect(Collectors.toList());
    }

    public Map<Integer, Set<String>> getProductUsers() {
        return productUsers;
    }

    public void recordBehavior(BehaviorEventRequest request) {
        if (request.getUserId() == null || request.getUserId().isBlank() || request.getProductId() == null) {
            throw new IllegalArgumentException("userId and productId are required");
        }

        ProductVO product = productCatalog.get(request.getProductId());
        if (product == null) {
            throw new IllegalArgumentException("Unknown productId: " + request.getProductId());
        }

        String action = normalizeAction(request.getAction());
        double weight = actionWeight(action);
        long timestamp = request.getTimestamp() != null ? request.getTimestamp() : System.currentTimeMillis();
        long now = System.currentTimeMillis();
        if (timestamp > now + TimeUnit.MINUTES.toMillis(5)
                || timestamp < now - TimeUnit.SECONDS.toMillis(historyTtlSeconds)) {
            throw new IllegalArgumentException("timestamp must be within the configured history window and not in the future");
        }
        String scene = request.getScene() != null ? request.getScene() : "home-feed";

        totalEvents.incrementAndGet();
        actionCounts.computeIfAbsent(action, key -> new AtomicLong()).incrementAndGet();
        categoryEventCounts.computeIfAbsent(product.getCategoryId(), key -> new AtomicLong()).incrementAndGet();
        if ("purchase".equals(action)) {
            categoryPurchaseCounts.computeIfAbsent(product.getCategoryId(), key -> new AtomicLong()).incrementAndGet();
        }
        categoryUsers.computeIfAbsent(product.getCategoryId(), key -> ConcurrentHashMap.newKeySet())
                .add(request.getUserId());
        activeUsers.add(request.getUserId());
        long minuteBucket = timestamp - Math.floorMod(timestamp, 60_000L);
        minuteEventCounts.computeIfAbsent(minuteBucket, key -> new AtomicLong()).incrementAndGet();
        minuteEventCounts.keySet().removeIf(bucket -> bucket < minuteBucket - 29 * 60_000L);
        if ("dislike".equals(action)) {
            Map<Integer, Long> positives = userProducts.get(request.getUserId());
            if (positives != null) {
                positives.remove(product.getProductId());
            }
            Set<String> positiveUsers = productUsers.get(product.getProductId());
            if (positiveUsers != null) {
                positiveUsers.remove(request.getUserId());
            }
            userSuppressedProducts.computeIfAbsent(request.getUserId(), key -> new ConcurrentHashMap<>())
                    .put(product.getProductId(), timestamp);
        } else {
            userProducts.computeIfAbsent(request.getUserId(), key -> new ConcurrentHashMap<>())
                    .put(product.getProductId(), timestamp);
            Map<Integer, Long> suppressed = userSuppressedProducts.get(request.getUserId());
            if (suppressed != null) {
                suppressed.remove(product.getProductId());
            }
            productUsers.computeIfAbsent(product.getProductId(), key -> ConcurrentHashMap.newKeySet())
                    .add(request.getUserId());
        }
        updateUserProfile(request.getUserId(), product, weight);
        updateProductMetrics(product, action, weight);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", "evt-" + UUID.randomUUID());
        event.put("userId", request.getUserId());
        event.put("productId", product.getProductId());
        event.put("productName", product.getProductName());
        event.put("categoryId", product.getCategoryId());
        event.put("categoryName", product.getCategoryName());
        event.put("action", action);
        event.put("scene", scene);
        event.put("timestamp", timestamp);
        event.put("color", product.getColor());
        event.put("origin", product.getOrigin());
        event.put("style", product.getStyle());
        event.put("price", product.getPrice());
        recentEvents.addFirst(event);
        while (recentEvents.size() > 40) {
            recentEvents.pollLast();
        }

        writeEventToRedis(request.getUserId(), product, action, weight, timestamp);
        publishEventToKafka(event);
    }

    public List<Map<String, Object>> getRecentEvents() {
        return new ArrayList<>(recentEvents);
    }

    public Map<String, Object> getCounters() {
        long events = totalEvents.get();
        long currentMinute = System.currentTimeMillis();
        currentMinute -= Math.floorMod(currentMinute, 60_000L);
        long purchases = actionCounts.getOrDefault("purchase", new AtomicLong()).get();

        Map<String, Object> counters = new LinkedHashMap<>();
        counters.put("totalEvents", events);
        counters.put("eventsPerMinute", minuteEventCounts.getOrDefault(currentMinute, new AtomicLong()).get());
        counters.put("totalUsers", activeUsers.size());
        counters.put("totalProducts", productCatalog.size());
        counters.put("avgConversionRate", events == 0 ? 0.0 : (double) purchases / events);
        return counters;
    }

    public Map<String, Long> getActionCounts() {
        Map<String, Long> snapshot = new LinkedHashMap<>();
        actionCounts.forEach((action, count) -> snapshot.put(action, count.get()));
        return snapshot;
    }

    public Map<Long, Long> getEventTrend(int minutes) {
        long currentMinute = System.currentTimeMillis();
        currentMinute -= Math.floorMod(currentMinute, 60_000L);
        Map<Long, Long> result = new LinkedHashMap<>();
        for (int offset = minutes - 1; offset >= 0; offset--) {
            long bucket = currentMinute - offset * 60_000L;
            result.put(bucket, minuteEventCounts.getOrDefault(bucket, new AtomicLong()).get());
        }
        return result;
    }

    public RuntimeCategoryStats getCategoryRuntimeStats(int categoryId) {
        return new RuntimeCategoryStats(
                categoryEventCounts.getOrDefault(categoryId, new AtomicLong()).get(),
                categoryPurchaseCounts.getOrDefault(categoryId, new AtomicLong()).get(),
                categoryUsers.getOrDefault(categoryId, Set.of()).size());
    }

    public Map<String, Object> getFeatureSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("available", List.of("user.styleScores", "user.colorScores", "user.originScores", "item.hotScore", "item.category"));
        schema.put("externalFeatureStore", false);
        schema.put("ttl", Map.of("hotList", hotListTtlSeconds + "s", "history", historyTtlSeconds + "s", "recommendation", cacheTtl + "s"));
        schema.put("fallback", "cold-start: category hot list + diversity guard");
        return schema;
    }

    public Map<String, Object> getModelRegistry() {
        Map<String, Object> registry = new LinkedHashMap<>();
        registry.put("ranker", "weighted-ranker-demo-v1");
        registry.put("reranker", "policy-reranker-v2");
        registry.put("embedding", "in-memory-tag-vector");
        registry.put("mode", "simulated-local");
        registry.put("loadedAt", applicationStartedAt);
        return registry;
    }

    private List<ProductVO> readHotProductsFromRedis(int topN, Integer categoryId) {
        if (!redisEnabled || redisTemplate == null) {
            return Collections.emptyList();
        }
        try {
            String key = categoryId == null ? "hot:products" : "hot:products:" + categoryId;
            Set<Object> ids = redisTemplate.opsForZSet().reverseRange(key, 0, topN - 1);
            if (ids == null || ids.isEmpty()) {
                return Collections.emptyList();
            }
            List<ProductVO> products = ids.stream()
                    .map(String::valueOf)
                    .map(Integer::parseInt)
                    .map(productCatalog::get)
                    .filter(p -> p != null)
                    .collect(Collectors.toCollection(ArrayList::new));
            Set<Integer> selectedIds = products.stream().map(ProductVO::getProductId).collect(Collectors.toSet());
            productCatalog.values().stream()
                    .filter(product -> categoryId == null || product.getCategoryId() == categoryId)
                    .filter(product -> !selectedIds.contains(product.getProductId()))
                    .sorted(Comparator.comparingDouble(ProductVO::getHotScore).reversed())
                    .limit(Math.max(0, topN - products.size()))
                    .forEach(products::add);
            return products;
        } catch (Exception e) {
            LOG.debug("Redis hot product read failed, using memory fallback: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readUserProfileFromHBase(String userId) {
        if (!hbaseEnabled || hbaseConnection == null) {
            return Collections.emptyMap();
        }
        try (Table table = hbaseConnection.getTable(TableName.valueOf("user"))) {
            Result result = table.get(new Get(Bytes.toBytes(userId)));
            if (result.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, Double> colorScores = readScoreMap(result, "colorMap");
            Map<String, Double> originScores = readScoreMap(result, "originMap");
            Map<String, Double> styleScores = readScoreMap(result, "styleMap");
            Map<String, Object> profile = new LinkedHashMap<>();
            profile.put("colorScores", colorScores);
            profile.put("originScores", originScores);
            profile.put("styleScores", styleScores);
            profile.put("topColor", topKey(colorScores));
            profile.put("topOrigin", topKey(originScores));
            profile.put("topStyle", topKey(styleScores));
            profile.put("totalEvents", parseLong(result.getValue(Bytes.toBytes("info"), Bytes.toBytes("totalEvents"))));
            profile.put("segment", "stream-profile");
            return profile;
        } catch (Exception exception) {
            LOG.warn("HBase user profile read failed for {}: {}", userId, exception.getMessage());
            return Collections.emptyMap();
        }
    }

    private Set<Integer> readUserProductsFromHBase(String userId) {
        if (!hbaseEnabled || hbaseConnection == null) {
            return Collections.emptySet();
        }
        Set<Integer> productIds = new HashSet<>();
        Scan scan = new Scan().setRowPrefixFilter(Bytes.toBytes(userId + ":"));
        try (Table table = hbaseConnection.getTable(TableName.valueOf("p_history"));
             ResultScanner scanner = table.getScanner(scan)) {
            for (Result result : scanner) {
                byte[] value = result.getValue(Bytes.toBytes("info"), Bytes.toBytes("data"));
                if (value == null) {
                    continue;
                }
                Map<String, Object> record = MAPPER.readValue(value, Map.class);
                Object products = record.get("products");
                if (products instanceof Collection<?> collection) {
                    collection.stream().map(String::valueOf).map(Integer::parseInt).forEach(productIds::add);
                }
            }
        } catch (Exception exception) {
            LOG.warn("HBase user history read failed for {}: {}", userId, exception.getMessage());
        }
        return productIds;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Double> readScoreMap(Result result, String qualifier) throws Exception {
        byte[] value = result.getValue(Bytes.toBytes("profile"), Bytes.toBytes(qualifier));
        if (value == null) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> raw = MAPPER.readValue(value, Map.class);
        Map<String, Double> scores = new LinkedHashMap<>();
        raw.forEach((key, score) -> scores.put(key, ((Number) score).doubleValue()));
        return scores;
    }

    private long parseLong(byte[] value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(Bytes.toString(value));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private void writeEventToRedis(String userId, ProductVO product, String action, double weight, long timestamp) {
        if (!redisEnabled || redisTemplate == null) {
            return;
        }
        try {
            String userProductsKey = "user:products:" + userId;
            String suppressedProductsKey = "user:suppressed:" + userId;
            String globalHotKey = "hot:products";
            String categoryHotKey = "hot:products:" + product.getCategoryId();
            if ("dislike".equals(action)) {
                redisTemplate.opsForZSet().remove(userProductsKey, product.getProductId());
                redisTemplate.opsForZSet().add(suppressedProductsKey, product.getProductId(), timestamp);
            } else {
                redisTemplate.opsForZSet().add(userProductsKey, product.getProductId(), timestamp);
                redisTemplate.opsForZSet().remove(suppressedProductsKey, product.getProductId());
            }
            redisTemplate.opsForZSet().incrementScore(globalHotKey, product.getProductId(), weight);
            redisTemplate.opsForZSet().incrementScore(categoryHotKey, product.getProductId(), weight);
            redisTemplate.expire(userProductsKey, historyTtlSeconds, TimeUnit.SECONDS);
            redisTemplate.expire(suppressedProductsKey, historyTtlSeconds, TimeUnit.SECONDS);
            redisTemplate.expire(globalHotKey, hotListTtlSeconds, TimeUnit.SECONDS);
            redisTemplate.expire(categoryHotKey, hotListTtlSeconds, TimeUnit.SECONDS);
            redisTemplate.opsForValue().increment("dashboard:totalEvents");
            redisTemplate.opsForValue().increment("dashboard:action:" + action);
        } catch (Exception e) {
            LOG.debug("Redis event write failed, memory state already updated: {}", e.getMessage());
        }
    }

    private void publishEventToKafka(Map<String, Object> event) {
        if (!kafkaEnabled || kafkaTemplate == null) {
            return;
        }
        try {
            kafkaTemplate.send("user-behavior", String.valueOf(event.get("userId")), MAPPER.writeValueAsString(event))
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            LOG.error("Kafka publish failed for user {}", event.get("userId"), exception);
                        }
                    });
        } catch (Exception e) {
            LOG.debug("Kafka publish failed, event kept in local timeline: {}", e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void updateUserProfile(String userId, ProductVO product, double weight) {
        Map<String, Object> profile = userProfiles.computeIfAbsent(userId, this::generateProfile);
        synchronized (profile) {
            addScore((Map<String, Double>) profile.get("colorScores"), product.getColor(), weight);
            addScore((Map<String, Double>) profile.get("originScores"), product.getOrigin(), weight * 0.8);
            addScore((Map<String, Double>) profile.get("styleScores"), product.getStyle(), weight * 1.2);
            profile.put("totalEvents", ((Number) profile.getOrDefault("totalEvents", 0)).longValue() + 1);
            profile.put("topColor", topKey((Map<String, Double>) profile.get("colorScores")));
            profile.put("topOrigin", topKey((Map<String, Double>) profile.get("originScores")));
            profile.put("topStyle", topKey((Map<String, Double>) profile.get("styleScores")));
        }
    }

    private void updateProductMetrics(ProductVO product, String action, double weight) {
        productCatalog.compute(product.getProductId(), (id, current) -> {
            ProductVO source = current == null ? product : current;
            return copyProduct(source)
                    .hotScore(Math.max(0, source.getHotScore() + weight))
                    .clickCount(source.getClickCount() + ("click".equals(action) ? 1 : 0))
                    .collectCount(source.getCollectCount() + ("collect".equals(action) ? 1 : 0))
                    .purchaseCount(source.getPurchaseCount() + ("purchase".equals(action) ? 1 : 0))
                    .build();
        });
    }

    private ProductVO.ProductVOBuilder copyProduct(ProductVO product) {
        return ProductVO.builder()
                .productId(product.getProductId())
                .productName(product.getProductName())
                .categoryId(product.getCategoryId())
                .categoryName(product.getCategoryName())
                .price(product.getPrice())
                .color(product.getColor())
                .origin(product.getOrigin())
                .style(product.getStyle())
                .imageUrl(product.getImageUrl())
                .tags(product.getTags())
                .channel(product.getChannel())
                .hotScore(product.getHotScore())
                .featureScore(product.getFeatureScore())
                .modelScore(product.getModelScore())
                .diversityScore(product.getDiversityScore())
                .recommendScore(product.getRecommendScore())
                .clickCount(product.getClickCount())
                .collectCount(product.getCollectCount())
                .purchaseCount(product.getPurchaseCount())
                .reason(product.getReason());
    }

    private String normalizeAction(String action) {
        if (action == null || action.isBlank()) {
            return "click";
        }
        return switch (action.toLowerCase()) {
            case "view", "browse", "exposure" -> "browse";
            case "favorite", "like" -> "collect";
            case "buy", "order" -> "purchase";
            case "dislike" -> "dislike";
            case "click", "collect", "purchase", "recommend_click" -> action.toLowerCase();
            default -> throw new IllegalArgumentException("Unsupported action: " + action);
        };
    }

    private double actionWeight(String action) {
        return switch (action) {
            case "browse" -> 1.0;
            case "click" -> 2.0;
            case "collect" -> 5.0;
            case "purchase" -> 10.0;
            case "dislike" -> -6.0;
            case "recommend_click" -> 3.0;
            default -> throw new IllegalArgumentException("Unsupported action: " + action);
        };
    }

    private void addScore(Map<String, Double> map, String key, double delta) {
        map.merge(key, delta, Double::sum);
    }

    private String topKey(Map<String, Double> map) {
        return map.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("unknown");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> deepCopyProfile(Map<String, Object> profile) {
        return MAPPER.convertValue(profile, Map.class);
    }

    private Map<String, Object> generateProfile(String userId) {
        Random random = new Random(userId.hashCode());
        Map<String, Object> profile = new LinkedHashMap<>();

        Map<String, Double> colorScores = new LinkedHashMap<>();
        Map<String, Double> originScores = new LinkedHashMap<>();
        Map<String, Double> styleScores = new LinkedHashMap<>();

        for (String color : List.of("black", "white", "green", "gold", "silver", "blue")) {
            colorScores.put(color, 1 + random.nextDouble() * 9);
        }
        for (String origin : List.of("china", "japan", "italy", "germany", "usa", "korea")) {
            originScores.put(origin, 1 + random.nextDouble() * 9);
        }
        for (String style : List.of("minimalist", "luxury", "sport", "classic", "outdoor", "business")) {
            styleScores.put(style, 1 + random.nextDouble() * 9);
        }

        profile.put("colorScores", colorScores);
        profile.put("originScores", originScores);
        profile.put("styleScores", styleScores);
        profile.put("totalEvents", 60 + random.nextInt(420));
        profile.put("topColor", topKey(colorScores));
        profile.put("topOrigin", topKey(originScores));
        profile.put("topStyle", topKey(styleScores));
        profile.put("segment", random.nextBoolean() ? "high-intent" : "explorer");
        return profile;
    }

    private void initializeCatalog() {
        String[][] categories = {
                {"1", "智能穿戴", "health", "sport"},
                {"2", "家居生活", "minimalist", "classic"},
                {"3", "美妆护理", "luxury", "green"},
                {"4", "户外运动", "outdoor", "sport"},
                {"5", "数码影音", "business", "black"},
                {"6", "轻奢配饰", "luxury", "gold"}
        };
        String[] colors = {"black", "white", "green", "gold", "silver", "blue"};
        String[] origins = {"china", "japan", "italy", "germany", "usa", "korea"};
        String[] styles = {"minimalist", "luxury", "sport", "classic", "outdoor", "business"};
        Random random = new Random(202607);

        for (int i = 1; i <= 72; i++) {
            String[] category = categories[(i - 1) % categories.length];
            int categoryId = Integer.parseInt(category[0]);
            String color = colors[random.nextInt(colors.length)];
            String origin = origins[random.nextInt(origins.length)];
            String style = styles[random.nextInt(styles.length)];
            List<String> tags = List.of(category[2], category[3], color, style);

            ProductVO product = ProductVO.builder()
                    .productId(i)
                    .productName(category[1] + " Pro " + String.format("%02d", i))
                    .categoryId(categoryId)
                    .categoryName(category[1])
                    .price(Math.round((129 + random.nextDouble() * 1299) * 100) / 100.0)
                    .color(color)
                    .origin(origin)
                    .style(style)
                    .imageUrl("")
                    .tags(tags)
                    .hotScore(260 + random.nextDouble() * 900)
                    .clickCount(400 + random.nextInt(9000))
                    .collectCount(80 + random.nextInt(2800))
                    .purchaseCount(20 + random.nextInt(960))
                    .reason("trending now")
                    .build();

            productCatalog.put(i, product);
            productProfiles.put(i, buildProductVector(product));

            Set<String> users = ConcurrentHashMap.newKeySet();
            int userCount = 30 + random.nextInt(160);
            for (int u = 0; u < userCount; u++) {
                users.add("user_" + (1000 + random.nextInt(1600)));
            }
            productUsers.put(i, users);
        }
    }

    private Map<String, Double> buildProductVector(ProductVO product) {
        Map<String, Double> vector = new HashMap<>();
        vector.put("color:" + product.getColor(), 1.0);
        vector.put("origin:" + product.getOrigin(), 0.8);
        vector.put("style:" + product.getStyle(), 1.3);
        vector.put("category:" + product.getCategoryId(), 1.1);
        if (product.getTags() != null) {
            for (String tag : product.getTags()) {
                vector.put("tag:" + tag, 0.7);
            }
        }
        return vector;
    }

    private void seedUserBehavior() {
        for (int i = 1; i <= 8; i++) {
            String userId = "user_demo_" + i;
            getUserProfile(userId);
            for (int j = 0; j < 5; j++) {
                int productId = 1 + ((i * 7 + j * 3) % productCatalog.size());
                userProducts.computeIfAbsent(userId, key -> new ConcurrentHashMap<>())
                        .put(productId, System.currentTimeMillis());
                productUsers.computeIfAbsent(productId, key -> ConcurrentHashMap.newKeySet()).add(userId);
            }
        }
    }

    public record RuntimeCategoryStats(long eventCount, long purchaseCount, long uniqueUsers) {
    }
}

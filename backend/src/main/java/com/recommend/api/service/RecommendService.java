package com.recommend.api.service;

import com.recommend.api.model.dto.RecommendRequest;
import com.recommend.api.model.vo.ProductVO;
import com.recommend.api.model.vo.RecommendResultVO;
import com.recommend.api.model.vo.StrategyPolicyVO;
import com.recommend.api.util.SimilarityUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Product-level recommendation orchestrator.
 *
 * The implementation mirrors the architecture diagram:
 * experiment routing, multi-channel recall, feature join, ranking, reranking
 * and serving metadata for frontend observability.
 */
@Service
public class RecommendService {

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private StrategyPolicyService strategyPolicyService;

    @Autowired
    private RecommendationCacheService recommendationCacheService;

    @Autowired
    private RecommendationMetricsService recommendationMetricsService;

    @Value("${recommendation.top-n:10}")
    private int defaultTopN;

    public RecommendResultVO recommend(RecommendRequest request) {
        long started = System.nanoTime();
        String tracedRequestId = MDC.get("requestId");
        String requestId = tracedRequestId == null
                ? "rec-" + UUID.randomUUID().toString().substring(0, 8)
                : tracedRequestId;
        StrategyPolicyVO policy = strategyPolicyService.getActivePolicy();
        String userId = request.getUserId() == null || request.getUserId().isBlank()
                ? "user_demo_1"
                : request.getUserId();
        String scene = request.getScene() == null ? "home-feed" : request.getScene();
        String strategy = request.getStrategy() == null ? "hybrid" : request.getStrategy();
        int topN = Math.max(1, Math.min(50, request.getTopN() == null ? defaultTopN : request.getTopN()));
        String experimentId = routeExperiment(userId, scene);
        String cacheKey = recommendationCacheService.key(
                userId, scene, strategy, request.getCategoryId(), topN, policy.getVersion());
        RecommendResultVO cached = recommendationCacheService.get(cacheKey);
        if (cached != null) {
            RecommendResultVO result = cacheHit(cached, requestId, started);
            recommendationMetricsService.record(result.getLatencyMs(), true);
            return result;
        }

        long t0 = System.nanoTime();
        Map<String, Object> userProfile = engineDataService.getUserProfile(userId);
        Set<Integer> history = engineDataService.getUserProducts(userId);
        Set<Integer> positiveHistory = engineDataService.getPositiveUserProducts(userId);
        List<RecommendResultVO.PipelineStage> pipeline = new ArrayList<>();
        pipeline.add(stage(1, "策略与实验路由", "Policy Router", policy.getVersion() + " / " + experimentId, 1, 1, elapsedMs(t0)));

        long t1 = System.nanoTime();
        int candidateLimit = topN * policy.getCandidateMultiplier();
        List<ProductVO> rawHotProducts = withChannel(
                engineDataService.getHotProducts(candidateLimit, request.getCategoryId()), "hot", "Redis hot list");
        List<ProductVO> rawCollaborativeProducts = withChannel(
                collaborativeRecall(userId, positiveHistory, candidateLimit, request.getCategoryId()), "cf", "similar users");
        List<ProductVO> rawProfileProducts = withChannel(
                profileRecall(userProfile, candidateLimit, request.getCategoryId()), "profile", "user profile");
        List<ProductVO> rawVectorProducts = withChannel(
                vectorRecall(userProfile, positiveHistory, candidateLimit, request.getCategoryId()), "vector", "vector similarity");
        int recallSize = rawHotProducts.size() + rawCollaborativeProducts.size()
                + rawProfileProducts.size() + rawVectorProducts.size();
        int seenFiltered = policy.isFilterInteracted()
                ? countInteractedCandidates(history, rawHotProducts, rawCollaborativeProducts, rawProfileProducts, rawVectorProducts)
                : 0;
        List<ProductVO> hotProducts = filterInteracted(rawHotProducts, history, policy);
        List<ProductVO> collaborativeProducts = filterInteracted(rawCollaborativeProducts, history, policy);
        List<ProductVO> profileProducts = filterInteracted(rawProfileProducts, history, policy);
        List<ProductVO> vectorProducts = filterInteracted(rawVectorProducts, history, policy);
        pipeline.add(stage(2, "多路召回", "Redis + HBase + Vector", "hot / CF / profile / ANN", 0, recallSize, elapsedMs(t1)));

        long t2 = System.nanoTime();
        LinkedHashMap<Integer, ProductVO> candidates = new LinkedHashMap<>();
        mergeCandidates(candidates, hotProducts);
        mergeCandidates(candidates, collaborativeProducts);
        mergeCandidates(candidates, profileProducts);
        mergeCandidates(candidates, vectorProducts);
        pipeline.add(stage(3, "候选融合", "Fusion", "dedupe + interacted-filter + quota", recallSize, candidates.size(), elapsedMs(t2)));

        long t3 = System.nanoTime();
        Map<String, Double> userVector = buildUserVector(userProfile);
        double maxHotScore = engineDataService.getCatalog().stream()
                .mapToDouble(ProductVO::getHotScore)
                .max()
                .orElse(1.0);
        pipeline.add(stage(4, "特征拼接", "Feature Join", "profile + item + context", candidates.size(), candidates.size(), elapsedMs(t3)));

        long t4 = System.nanoTime();
        List<ProductVO> ranked = candidates.values().stream()
                .map(product -> scoreProduct(product, userVector, positiveHistory, maxHotScore, experimentId, policy))
                .sorted(Comparator.comparingDouble(ProductVO::getModelScore).reversed())
                .collect(Collectors.toList());
        pipeline.add(stage(5, "精排打分", policy.getModelVersion(), "weighted demo ranker", candidates.size(), ranked.size(), elapsedMs(t4)));

        long t5 = System.nanoTime();
        RerankOutcome rerankOutcome = rerank(ranked, topN, policy);
        List<ProductVO> reranked = rerankOutcome.products();
        pipeline.add(stage(6, "重排与约束", "Policy Reranker", "diversity + exploration + category quota", ranked.size(), reranked.size(), elapsedMs(t5)));

        long t6 = System.nanoTime();
        List<ProductVO> finalProducts = selectStrategy(strategy, hotProducts, collaborativeProducts, profileProducts, vectorProducts, reranked, topN);
        pipeline.add(stage(7, "缓存与返回", "Result Cache", "ttl " + policy.getCacheTtlSeconds() + "s", reranked.size(), finalProducts.size(), elapsedMs(t6)));
        long latencyMs = (System.nanoTime() - started) / 1_000_000L;

        RecommendResultVO result = RecommendResultVO.builder()
                .requestId(requestId)
                .userId(userId)
                .scene(scene)
                .strategy(strategy)
                .experimentId(experimentId)
                .policyVersion(policy.getVersion())
                .modelVersion(policy.getModelVersion() + " + policy-reranker-v2")
                .latencyMs(latencyMs)
                .hotProducts(hotProducts.stream().limit(topN).collect(Collectors.toList()))
                .collaborativeProducts(collaborativeProducts.stream().limit(topN).collect(Collectors.toList()))
                .profileProducts(profileProducts.stream().limit(topN).collect(Collectors.toList()))
                .vectorProducts(vectorProducts.stream().limit(topN).collect(Collectors.toList()))
                .hybridProducts(finalProducts)
                .recallChannels(buildRecallChannels(hotProducts, collaborativeProducts, profileProducts, vectorProducts, policy))
                .pipeline(pipeline)
                .timestamp(System.currentTimeMillis())
                .userProfile(userProfile)
                .runtimeContext(buildRuntimeContext(requestId, userId, scene, history, positiveHistory, experimentId, policy))
                .guardrails(buildGuardrails(positiveHistory, seenFiltered, rerankOutcome, policy))
                .build();
        recommendationCacheService.put(userId, cacheKey, result, policy.getCacheTtlSeconds());
        recommendationMetricsService.record(latencyMs, false);
        return result;
    }

    public void recordBehavior(String userId, int productId, int action) {
        com.recommend.api.model.dto.BehaviorEventRequest request = new com.recommend.api.model.dto.BehaviorEventRequest();
        request.setUserId(userId);
        request.setProductId(productId);
        request.setAction(switch (action) {
            case 1 -> "browse";
            case 2 -> "click";
            case 3 -> "collect";
            case 4 -> "purchase";
            default -> "click";
        });
        engineDataService.recordBehavior(request);
        recommendationCacheService.invalidateUser(userId);
    }

    private RecommendResultVO cacheHit(RecommendResultVO cached, String requestId, long started) {
        Map<String, Object> runtimeContext = new LinkedHashMap<>(cached.getRuntimeContext());
        runtimeContext.put("requestId", requestId);
        runtimeContext.put("cacheHit", true);
        int size = cached.getHybridProducts() == null ? 0 : cached.getHybridProducts().size();
        return RecommendResultVO.builder()
                .requestId(requestId)
                .userId(cached.getUserId())
                .scene(cached.getScene())
                .strategy(cached.getStrategy())
                .experimentId(cached.getExperimentId())
                .policyVersion(cached.getPolicyVersion())
                .modelVersion(cached.getModelVersion())
                .latencyMs(elapsedMs(started))
                .hotProducts(cached.getHotProducts())
                .collaborativeProducts(cached.getCollaborativeProducts())
                .profileProducts(cached.getProfileProducts())
                .vectorProducts(cached.getVectorProducts())
                .hybridProducts(cached.getHybridProducts())
                .recallChannels(cached.getRecallChannels())
                .pipeline(List.of(stage(1, "结果缓存命中", "Result Cache", "policy-aware cache key", size, size, elapsedMs(started))))
                .timestamp(System.currentTimeMillis())
                .userProfile(cached.getUserProfile())
                .runtimeContext(runtimeContext)
                .guardrails(cached.getGuardrails())
                .build();
    }

    private List<ProductVO> collaborativeRecall(String userId, Set<Integer> history, int limit, Integer categoryId) {
        if (history.isEmpty()) {
            return engineDataService.getHotProducts(limit, categoryId);
        }

        Map<Integer, Double> scores = new HashMap<>();
        Map<Integer, Set<String>> productUsers = engineDataService.getProductUsers();
        for (Integer sourceProductId : history) {
            Set<String> sourceUsers = productUsers.getOrDefault(sourceProductId, Set.of(userId));
            for (ProductVO candidate : engineDataService.getCatalog()) {
                if (categoryId != null && candidate.getCategoryId() != categoryId) {
                    continue;
                }
                if (history.contains(candidate.getProductId())) {
                    continue;
                }
                Set<String> candidateUsers = productUsers.getOrDefault(candidate.getProductId(), Set.of());
                double similarity = SimilarityUtil.collaborativeFilteringSimilarity(sourceUsers, candidateUsers);
                scores.merge(candidate.getProductId(), similarity, Math::max);
            }
        }

        return scores.entrySet().stream()
                .sorted(Map.Entry.<Integer, Double>comparingByValue().reversed())
                .limit(limit)
                .map(entry -> withScore(engineDataService.getProduct(entry.getKey()), entry.getValue(), "相似用户也喜欢"))
                .collect(Collectors.toList());
    }

    private List<ProductVO> profileRecall(Map<String, Object> userProfile, int limit, Integer categoryId) {
        Map<String, Double> userVector = buildUserVector(userProfile);
        return engineDataService.getProductProfiles().entrySet().stream()
                .filter(entry -> matchesCategory(entry.getKey(), categoryId))
                .map(entry -> Map.entry(entry.getKey(), SimilarityUtil.cosineSimilarity(userVector, entry.getValue())))
                .sorted(Map.Entry.<Integer, Double>comparingByValue().reversed())
                .limit(limit)
                .map(entry -> withScore(engineDataService.getProduct(entry.getKey()), entry.getValue(), "匹配用户画像"))
                .collect(Collectors.toList());
    }

    private List<ProductVO> vectorRecall(Map<String, Object> userProfile, Set<Integer> history, int limit,
                                         Integer categoryId) {
        Map<String, Double> queryVector = history.isEmpty()
                ? buildUserVector(userProfile)
                : averageHistoryVector(history);

        return engineDataService.getProductProfiles().entrySet().stream()
                .filter(entry -> !history.contains(entry.getKey()))
                .filter(entry -> matchesCategory(entry.getKey(), categoryId))
                .map(entry -> Map.entry(entry.getKey(), SimilarityUtil.cosineSimilarity(queryVector, entry.getValue())))
                .sorted(Map.Entry.<Integer, Double>comparingByValue().reversed())
                .limit(limit)
                .map(entry -> withScore(engineDataService.getProduct(entry.getKey()), entry.getValue(), "向量近邻召回"))
                .collect(Collectors.toList());
    }

    private ProductVO scoreProduct(ProductVO product, Map<String, Double> userVector, Set<Integer> history,
                                   double maxHotScore, String experimentId, StrategyPolicyVO policy) {
        Map<String, Double> productVector = engineDataService.getProductProfiles()
                .getOrDefault(product.getProductId(), Map.of());
        double hotScore = product.getHotScore() / Math.max(1.0, maxHotScore);
        double profileScore = SimilarityUtil.cosineSimilarity(userVector, productVector);
        double cfScore = collaborativeScore(product.getProductId(), history);
        double vectorScore = profileScore * 0.72 + tagAffinity(userVector, productVector) * 0.28;
        double businessScore = Math.min(1.0, (product.getPurchaseCount() * 1.8 + product.getCollectCount()) / 6200.0);
        double experimentBoost = experimentId.endsWith("B") ? vectorScore * 0.04 : hotScore * 0.03;
        double featureScore = hotScore * 0.28 + profileScore * 0.34 + cfScore * 0.22 + vectorScore * 0.16;
        double modelScore = policy.getHotWeight() * hotScore
                + policy.getCfWeight() * cfScore
                + policy.getProfileWeight() * profileScore
                + policy.getVectorWeight() * vectorScore
                + businessScore * policy.getBusinessBoost()
                + experimentBoost;

        Map<String, Double> scoreBreakdown = new LinkedHashMap<>();
        scoreBreakdown.put("实时热度", round(policy.getHotWeight() * hotScore));
        scoreBreakdown.put("协同过滤", round(policy.getCfWeight() * cfScore));
        scoreBreakdown.put("画像匹配", round(policy.getProfileWeight() * profileScore));
        scoreBreakdown.put("向量相关", round(policy.getVectorWeight() * vectorScore));
        scoreBreakdown.put("业务增益", round(policy.getBusinessBoost() * businessScore));
        scoreBreakdown.put("实验增益", round(experimentBoost));

        return copyProduct(product)
                .featureScore(round(featureScore))
                .modelScore(round(modelScore))
                .recommendScore(round(modelScore))
                .reason(buildReason(hotScore, cfScore, profileScore, vectorScore))
                .scoreBreakdown(scoreBreakdown)
                .policyHits(new ArrayList<>())
                .build();
    }

    private RerankOutcome rerank(List<ProductVO> ranked, int topN, StrategyPolicyVO policy) {
        List<ProductVO> result = new ArrayList<>();
        Map<Integer, Integer> categoryCounts = new HashMap<>();
        Set<Integer> used = new HashSet<>();
        Set<Integer> categoryBlocked = new HashSet<>();
        int explorationApplied = 0;

        while (result.size() < topN && used.size() < ranked.size()) {
            ProductVO best = null;
            double bestScore = -1;
            double bestDiversityFactor = 1.0;
            double bestExploration = 0.0;
            for (ProductVO product : ranked) {
                if (used.contains(product.getProductId())) {
                    continue;
                }
                int categoryCount = categoryCounts.getOrDefault(product.getCategoryId(), 0);
                if (categoryCount >= policy.getMaxPerCategory()) {
                    categoryBlocked.add(product.getProductId());
                    continue;
                }
                double diversityFactor = 1.0 / (1.0 + categoryCount * policy.getDiversityPenalty());
                double hotRaw = product.getScoreBreakdown() == null
                        ? 0.0
                        : product.getScoreBreakdown().getOrDefault("实时热度", 0.0) / Math.max(0.0001, policy.getHotWeight());
                double noveltyScore = Math.max(0.0, 1.0 - hotRaw);
                double explorationContribution = noveltyScore * policy.getExplorationRate();
                double finalScore = (product.getModelScore() * (1.0 - policy.getExplorationRate())
                        + explorationContribution) * diversityFactor;
                if (finalScore > bestScore) {
                    best = product;
                    bestScore = finalScore;
                    bestDiversityFactor = diversityFactor;
                    bestExploration = explorationContribution;
                }
            }
            if (best == null) {
                break;
            }
            used.add(best.getProductId());
            categoryCounts.merge(best.getCategoryId(), 1, Integer::sum);
            Map<String, Double> breakdown = new LinkedHashMap<>(best.getScoreBreakdown());
            breakdown.put("探索增益", round(bestExploration));
            breakdown.put("多样性系数", round(bestDiversityFactor));
            List<String> policyHits = new ArrayList<>(best.getPolicyHits());
            if (bestDiversityFactor < 1.0) {
                policyHits.add("类目多样性降权");
            }
            if (bestExploration >= 0.02) {
                policyHits.add("探索流量增益");
                explorationApplied++;
            }
            result.add(copyProduct(best)
                    .diversityScore(round(bestDiversityFactor))
                    .recommendScore(round(bestScore))
                    .scoreBreakdown(breakdown)
                    .policyHits(policyHits)
                    .build());
        }

        if (result.size() < topN) {
            for (ProductVO product : ranked) {
                if (result.size() >= topN) {
                    break;
                }
                if (!used.add(product.getProductId())) {
                    continue;
                }
                List<String> policyHits = new ArrayList<>(product.getPolicyHits());
                policyHits.add("类目配额放宽补量");
                result.add(copyProduct(product)
                        .diversityScore(1.0)
                        .recommendScore(product.getModelScore())
                        .policyHits(policyHits)
                        .build());
            }
        }
        return new RerankOutcome(result, categoryBlocked.size(), explorationApplied);
    }

    private boolean matchesCategory(int productId, Integer categoryId) {
        if (categoryId == null) {
            return true;
        }
        ProductVO product = engineDataService.getProduct(productId);
        return product != null && product.getCategoryId() == categoryId;
    }

    private double collaborativeScore(int productId, Set<Integer> history) {
        if (history.isEmpty()) {
            return 0.0;
        }
        Map<Integer, Set<String>> productUsers = engineDataService.getProductUsers();
        Set<String> targetUsers = productUsers.getOrDefault(productId, Set.of());
        double max = 0.0;
        for (Integer sourceProductId : history) {
            Set<String> sourceUsers = productUsers.getOrDefault(sourceProductId, Set.of());
            max = Math.max(max, SimilarityUtil.collaborativeFilteringSimilarity(sourceUsers, targetUsers));
        }
        return max;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Double> buildUserVector(Map<String, Object> userProfile) {
        Map<String, Double> vector = new LinkedHashMap<>();
        addProfileVector(vector, "color", (Map<String, Object>) userProfile.get("colorScores"));
        addProfileVector(vector, "origin", (Map<String, Object>) userProfile.get("originScores"));
        addProfileVector(vector, "style", (Map<String, Object>) userProfile.get("styleScores"));
        return vector;
    }

    private void addProfileVector(Map<String, Double> vector, String prefix, Map<String, Object> scores) {
        if (scores == null) {
            return;
        }
        scores.forEach((key, value) -> vector.put(prefix + ":" + key, ((Number) value).doubleValue()));
    }

    private Map<String, Double> averageHistoryVector(Set<Integer> history) {
        Map<String, Double> vector = new LinkedHashMap<>();
        for (Integer productId : history) {
            Map<String, Double> productVector = engineDataService.getProductProfiles().get(productId);
            if (productVector == null) {
                continue;
            }
            productVector.forEach((key, value) -> vector.merge(key, value, Double::sum));
        }
        int count = Math.max(1, history.size());
        vector.replaceAll((key, value) -> value / count);
        return vector;
    }

    private double tagAffinity(Map<String, Double> userVector, Map<String, Double> productVector) {
        Set<String> keys = new LinkedHashSet<>(userVector.keySet());
        keys.retainAll(productVector.keySet());
        return Math.min(1.0, keys.size() / 4.0);
    }

    private void mergeCandidates(LinkedHashMap<Integer, ProductVO> candidates, List<ProductVO> products) {
        for (ProductVO product : products) {
            candidates.putIfAbsent(product.getProductId(), product);
        }
    }

    private List<ProductVO> filterInteracted(List<ProductVO> products, Set<Integer> history, StrategyPolicyVO policy) {
        if (!policy.isFilterInteracted() || history.isEmpty()) {
            return products;
        }
        return products.stream()
                .filter(product -> !history.contains(product.getProductId()))
                .collect(Collectors.toList());
    }

    @SafeVarargs
    private final int countInteractedCandidates(Set<Integer> history, List<ProductVO>... channels) {
        Set<Integer> matched = new HashSet<>();
        for (List<ProductVO> channel : channels) {
            channel.stream()
                    .map(ProductVO::getProductId)
                    .filter(history::contains)
                    .forEach(matched::add);
        }
        return matched.size();
    }

    private List<ProductVO> selectStrategy(String strategy,
                                           List<ProductVO> hotProducts,
                                           List<ProductVO> collaborativeProducts,
                                           List<ProductVO> profileProducts,
                                           List<ProductVO> vectorProducts,
                                           List<ProductVO> hybridProducts,
                                           int topN) {
        List<ProductVO> selected = switch (strategy) {
            case "hot" -> hotProducts;
            case "collaborative", "cf" -> collaborativeProducts;
            case "profile" -> profileProducts;
            case "vector" -> vectorProducts;
            default -> hybridProducts;
        };
        return selected.stream().limit(topN).collect(Collectors.toList());
    }

    private List<ProductVO> withChannel(List<ProductVO> products, String channel, String reason) {
        double maxHotScore = "hot".equals(channel)
                ? engineDataService.getCatalog().stream().mapToDouble(ProductVO::getHotScore).max().orElse(1.0)
                : 1.0;
        return products.stream()
                .map(product -> copyProduct(product)
                        .channel(channel)
                        .recommendScore(product.getRecommendScore() > 0
                                ? product.getRecommendScore()
                                : "hot".equals(channel) ? round(product.getHotScore() / maxHotScore) : 0.0)
                        .reason(product.getReason() == null ? reason : product.getReason())
                        .build())
                .collect(Collectors.toList());
    }

    private ProductVO withScore(ProductVO product, double score, String reason) {
        return copyProduct(product)
                .recommendScore(round(score))
                .reason(reason)
                .build();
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
                .hotScore(round(product.getHotScore()))
                .featureScore(product.getFeatureScore())
                .modelScore(product.getModelScore())
                .diversityScore(product.getDiversityScore())
                .recommendScore(product.getRecommendScore())
                .clickCount(product.getClickCount())
                .collectCount(product.getCollectCount())
                .purchaseCount(product.getPurchaseCount())
                .reason(product.getReason())
                .scoreBreakdown(product.getScoreBreakdown())
                .policyHits(product.getPolicyHits());
    }

    private List<RecommendResultVO.RecallChannel> buildRecallChannels(List<ProductVO> hotProducts,
                                                                      List<ProductVO> collaborativeProducts,
                                                                      List<ProductVO> profileProducts,
                                                                      List<ProductVO> vectorProducts,
                                                                      StrategyPolicyVO policy) {
        return List.of(
                channel("实时热榜", "hot", hotProducts.size(), policy.getHotWeight(), "Redis SortedSet"),
                channel("协同过滤", "cf", collaborativeProducts.size(), policy.getCfWeight(), "HBase user history"),
                channel("画像匹配", "profile", profileProducts.size(), policy.getProfileWeight(), "HBase user profile"),
                channel("向量近邻", "vector", vectorProducts.size(), policy.getVectorWeight(), "Vector DB / ANN")
        );
    }

    private RecommendResultVO.RecallChannel channel(String name, String code, int size, double weight, String source) {
        return RecommendResultVO.RecallChannel.builder()
                .name(name)
                .code(code)
                .size(size)
                .weight(weight)
                .source(source)
                .status("online")
                .build();
    }

    private RecommendResultVO.PipelineStage stage(int order, String name, String engine, String detail,
                                                  int inputSize, int outputSize, long costMs) {
        return RecommendResultVO.PipelineStage.builder()
                .order(order)
                .name(name)
                .engine(engine)
                .detail(detail)
                .inputSize(inputSize)
                .outputSize(outputSize)
                .costMs(costMs)
                .status("success")
                .build();
    }

    private Map<String, Object> buildRuntimeContext(String requestId, String userId, String scene, Set<Integer> history,
                                                     Set<Integer> positiveHistory, String experimentId,
                                                     StrategyPolicyVO policy) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("requestId", requestId);
        context.put("scene", scene);
        context.put("historySize", history.size());
        context.put("positiveHistorySize", positiveHistory.size());
        context.put("suppressedHistorySize", Math.max(0, history.size() - positiveHistory.size()));
        context.put("experimentId", experimentId);
        context.put("policyVersion", policy.getVersion());
        context.put("featureSchema", engineDataService.getFeatureSchema());
        context.put("modelRegistry", engineDataService.getModelRegistry());
        context.put("servingMode", "local-memory catalog; Redis hot-list and Kafka output are optional");
        return context;
    }

    private Map<String, Object> buildGuardrails(Set<Integer> history, int seenFiltered,
                                                 RerankOutcome outcome, StrategyPolicyVO policy) {
        Map<String, Object> guardrails = new LinkedHashMap<>();
        guardrails.put("coldStart", history.isEmpty());
        guardrails.put("filterInteracted", policy.isFilterInteracted());
        guardrails.put("interactedFiltered", seenFiltered);
        guardrails.put("categoryQuotaBlocked", outcome.categoryBlocked());
        guardrails.put("explorationApplied", outcome.explorationApplied());
        guardrails.put("maxPerCategory", policy.getMaxPerCategory());
        guardrails.put("fallback", history.isEmpty() ? "hot-list + diversity" : "none");
        return guardrails;
    }

    private String routeExperiment(String userId, String scene) {
        int bucket = Math.abs((userId + scene).hashCode()) % 100;
        return bucket < 50 ? "exp-home-feed-202607-A" : "exp-home-feed-202607-B";
    }

    private String buildReason(double hotScore, double cfScore, double profileScore, double vectorScore) {
        List<String> reasons = new ArrayList<>();
        if (profileScore > 0.35) {
            reasons.add("画像偏好匹配");
        }
        if (cfScore > 0.18) {
            reasons.add("相似用户偏好");
        }
        if (vectorScore > 0.32) {
            reasons.add("向量近邻");
        }
        if (hotScore > 0.72) {
            reasons.add("实时热度高");
        }
        if (reasons.isEmpty()) {
            return "多目标排序推荐";
        }
        return String.join(" / ", reasons);
    }

    private long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000L;
    }

    private double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private record RerankOutcome(List<ProductVO> products, int categoryBlocked, int explorationApplied) {
    }
}

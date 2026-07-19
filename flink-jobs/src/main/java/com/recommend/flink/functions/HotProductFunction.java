package com.recommend.flink.functions;

import com.recommend.flink.model.HotProduct;
import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hot Product Ranking Function
 * <p>
 * Computes a real-time hot score for each product based on user actions.
 * Uses a sliding time window approach with state to track:
 * - Recent action counts (clicks, collects, purchases)
 * - Time-decayed hot score
 * <p>
 * Hot Score Formula:
 * score = clicks * 1.0 + collects * 5.0 + purchases * 10.0
 * with time decay: score *= exp(-lambda * time_since_last_action)
 * <p>
 * Output: Top-N products by score, emitted every 10 seconds
 */
public class HotProductFunction extends KeyedProcessFunction<Integer, UserBehaviorEvent, HotProduct> {

    private static final Logger LOG = LoggerFactory.getLogger(HotProductFunction.class);

    private static final double DECAY_LAMBDA = 0.00001; // Very slow decay
    private static final long EMIT_INTERVAL = 10_000L;  // 10 seconds

    private transient ValueState<Double> scoreState;
    private transient ValueState<Long> lastActionTimeState;
    private transient ValueState<Long> clickCountState;
    private transient ValueState<Long> collectCountState;
    private transient ValueState<Long> purchaseCountState;
    private transient ValueState<Integer> categoryIdState;
    private transient ValueState<Long> nextTimerState;

    @Override
    public void open(OpenContext openContext) {
        scoreState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("hot-score", Double.class));
        lastActionTimeState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("last-action-time", Long.class));
        clickCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("click-count", Long.class));
        collectCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("collect-count", Long.class));
        purchaseCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("purchase-count", Long.class));
        categoryIdState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("category-id", Integer.class));
        nextTimerState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("next-timer", Long.class));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<HotProduct> out) throws Exception {
        // Get current state
        Double currentScore = scoreState.value();
        if (currentScore == null) currentScore = 0.0;

        Long lastTime = lastActionTimeState.value();
        if (lastTime == null) lastTime = event.getTimestamp();

        // Apply time decay
        long timeDiff = event.getTimestamp() - lastTime;
        if (timeDiff > 0) {
            currentScore *= Math.exp(-DECAY_LAMBDA * timeDiff);
        }

        // Add new action weight
        double actionWeight = switch (event.getAction()) {
            case "browse" -> 1.0;
            case "click" -> 2.0;
            case "collect" -> 5.0;
            case "purchase" -> 10.0;
            case "recommend_click" -> 3.0;
            case "dislike" -> -6.0;
            default -> 0.0;
        };
        currentScore += actionWeight;

        // Update counters
        Long clicks = clickCountState.value();
        if (clicks == null) clicks = 0L;
        Long collects = collectCountState.value();
        if (collects == null) collects = 0L;
        Long purchases = purchaseCountState.value();
        if (purchases == null) purchases = 0L;

        switch (event.getAction()) {
            case "click" -> clicks++;
            case "collect" -> collects++;
            case "purchase" -> purchases++;
        }

        // Save state
        scoreState.update(currentScore);
        lastActionTimeState.update(Math.max(lastTime, event.getTimestamp()));
        clickCountState.update(clicks);
        collectCountState.update(collects);
        purchaseCountState.update(purchases);
        categoryIdState.update(event.getCategoryId());

        Long nextTimer = nextTimerState.value();
        if (nextTimer == null) {
            nextTimer = ctx.timerService().currentProcessingTime() + EMIT_INTERVAL;
            ctx.timerService().registerProcessingTimeTimer(nextTimer);
            nextTimerState.update(nextTimer);
        }

        // Emit immediately for real-time updates
        out.collect(new HotProduct(
                event.getProductId(),
                event.getCategoryId(),
                currentScore,
                System.currentTimeMillis()
        ));

        LOG.debug("Product {} score updated: {} (clicks={}, collects={}, purchases={})",
                event.getProductId(), currentScore, clicks, collects, purchases);
    }

    @Override
    public void onTimer(long timestamp, OnTimerContext ctx, Collector<HotProduct> out) throws Exception {
        Double score = scoreState.value();
        Integer categoryId = categoryIdState.value();
        Long lastActionTime = lastActionTimeState.value();
        long now = System.currentTimeMillis();
        if (score != null && lastActionTime != null && now > lastActionTime) {
            score *= Math.exp(-DECAY_LAMBDA * (now - lastActionTime));
        }
        if (score != null && score > 0.01) {
            scoreState.update(score);
            lastActionTimeState.update(now);
            out.collect(new HotProduct(
                    ctx.getCurrentKey(),
                    categoryId == null ? 0 : categoryId,
                    score,
                    timestamp
            ));
            long nextTimer = ctx.timerService().currentProcessingTime() + EMIT_INTERVAL;
            ctx.timerService().registerProcessingTimeTimer(nextTimer);
            nextTimerState.update(nextTimer);
            return;
        }
        scoreState.clear();
        lastActionTimeState.clear();
        clickCountState.clear();
        collectCountState.clear();
        purchaseCountState.clear();
        categoryIdState.clear();
        nextTimerState.clear();
    }
}

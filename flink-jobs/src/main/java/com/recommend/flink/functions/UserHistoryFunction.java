package com.recommend.flink.functions;

import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.api.common.state.ListState;
import org.apache.flink.api.common.state.ListStateDescriptor;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.time.Duration;

/**
 * User Browsing History Function (for Collaborative Filtering)
 *
 * Tracks which products a user has browsed within each category.
 * This data feeds the Item-based Collaborative Filtering algorithm:
 *
 *   similarity(A, B) = |users who viewed both A and B| / sqrt(|users of A| * |users of B|)
 *
 * Maintains a ListState of recently viewed products per (userId, categoryId) key.
 * Periodically flushes to HBase p_history table.
 */
public class UserHistoryFunction extends KeyedProcessFunction<String, UserBehaviorEvent, String> {

    private static final Logger LOG = LoggerFactory.getLogger(UserHistoryFunction.class);
    private static final int MAX_HISTORY_SIZE = 50;
    private static final long FLUSH_INTERVAL = 30_000L; // 30 seconds

    private transient ListState<Integer> productHistoryState;
    private transient ValueState<Long> lastFlushTimeState;
    private transient ValueState<Long> nextFlushTimerState;

    @Override
    public void open(OpenContext openContext) {
        productHistoryState = getRuntimeContext().getListState(
                StateTtlSupport.withTtl(
                        new ListStateDescriptor<>("product-history", Integer.class),
                        Duration.ofDays(7)));
        lastFlushTimeState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("last-flush-time", Long.class),
                        Duration.ofDays(7)));
        nextFlushTimerState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("next-flush-timer", Long.class),
                        Duration.ofDays(7)));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<String> out) throws Exception {
        // Track positive interactions only. Dislikes are intentionally excluded
        // so they cannot become collaborative-filtering anchors.
        if ("browse".equals(event.getAction()) || "click".equals(event.getAction())
                || "collect".equals(event.getAction()) || "purchase".equals(event.getAction())
                || "recommend_click".equals(event.getAction())) {
            List<Integer> history = new ArrayList<>();
            productHistoryState.get().forEach(history::add);

            // Add product if not already in history
            if (!history.contains(event.getProductId())) {
                history.add(event.getProductId());

                // Trim to max size (keep most recent)
                while (history.size() > MAX_HISTORY_SIZE) {
                    history.remove(0);
                }

                // Update state
                productHistoryState.update(history);
            }

            // Register flush timer
            Long lastFlush = lastFlushTimeState.value();
            Long nextTimer = nextFlushTimerState.value();
            if ((lastFlush == null || ctx.timerService().currentProcessingTime() - lastFlush > FLUSH_INTERVAL)
                    && nextTimer == null) {
                nextTimer = ctx.timerService().currentProcessingTime() + 1000;
                ctx.timerService().registerProcessingTimeTimer(nextTimer);
                nextFlushTimerState.update(nextTimer);
            }

            LOG.debug("User {} category {} history: {} products",
                    event.getUserId(), event.getCategoryId(), history.size());
        }
    }

    @Override
    public void onTimer(long timestamp, OnTimerContext ctx, Collector<String> out) throws Exception {
        Long registered = nextFlushTimerState.value();
        if (registered == null || registered != timestamp) {
            return;
        }
        // Flush history to HBase as JSON
        List<Integer> history = new ArrayList<>();
        productHistoryState.get().forEach(history::add);

        if (!history.isEmpty()) {
            String key = ctx.getCurrentKey();
            String json = String.format("{\"key\":\"%s\",\"products\":%s,\"timestamp\":%d}",
                    key, history.toString(), timestamp);
            out.collect(json);

            lastFlushTimeState.update(timestamp);
            LOG.info("Flushed history for {}: {} products", key, history.size());
        }
        nextFlushTimerState.clear();
    }
}

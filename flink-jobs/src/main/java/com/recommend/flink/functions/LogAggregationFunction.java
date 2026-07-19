package com.recommend.flink.functions;

import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.api.common.state.MapState;
import org.apache.flink.api.common.state.MapStateDescriptor;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Log Aggregation Function (for Dashboard Analytics)
 *
 * Aggregates user behavior events by category and time window for the admin dashboard.
 * Computes:
 *   - Event count per category per window
 *   - Action type distribution (browse/click/collect/purchase)
 *   - Unique user count per window
 *   - Conversion rate (purchases / total events)
 *
 * Output is written to both HBase (con table) and Elasticsearch for the dashboard.
 */
public class LogAggregationFunction extends KeyedProcessFunction<Integer, UserBehaviorEvent, String> {

    private static final Logger LOG = LoggerFactory.getLogger(LogAggregationFunction.class);
    private static final long WINDOW_SIZE_MS = 60_000L; // 1 minute window

    private transient ValueState<Long> windowStartState;
    private transient ValueState<Long> eventCountState;
    private transient ValueState<Long> browseCountState;
    private transient ValueState<Long> clickCountState;
    private transient ValueState<Long> collectCountState;
    private transient ValueState<Long> purchaseCountState;
    private transient MapState<String, Boolean> uniqueUsersState;
    private transient ValueState<Long> uniqueUserCountState;
    private transient ValueState<Long> windowTimerState;

    @Override
    public void open(OpenContext openContext) {
        windowStartState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("window-start", Long.class));
        eventCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("event-count", Long.class));
        browseCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("browse-count", Long.class));
        clickCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("click-count", Long.class));
        collectCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("collect-count", Long.class));
        purchaseCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("purchase-count", Long.class));
        uniqueUsersState = getRuntimeContext().getMapState(
                new MapStateDescriptor<>("unique-users", String.class, Boolean.class));
        uniqueUserCountState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("unique-user-count", Long.class));
        windowTimerState = getRuntimeContext().getState(
                new ValueStateDescriptor<>("window-timer", Long.class));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<String> out) throws Exception {
        Long windowStart = windowStartState.value();
        long currentTime = event.getTimestamp();

        // Initialize window
        if (windowStart == null) {
            windowStart = currentTime;
            windowStartState.update(windowStart);
            eventCountState.update(0L);
            browseCountState.update(0L);
            clickCountState.update(0L);
            collectCountState.update(0L);
            purchaseCountState.update(0L);
            uniqueUserCountState.update(0L);
            registerWindowTimer(ctx);
        }

        // Check if window has expired
        if (currentTime - windowStart >= WINDOW_SIZE_MS) {
            // Emit aggregated data for the completed window
            emitAggregation(ctx, out, windowStart);
            // Reset window
            windowStart = currentTime;
            windowStartState.update(windowStart);
            eventCountState.update(0L);
            browseCountState.update(0L);
            clickCountState.update(0L);
            collectCountState.update(0L);
            purchaseCountState.update(0L);
            uniqueUsersState.clear();
            uniqueUserCountState.update(0L);
            registerWindowTimer(ctx);
        }

        // Increment counters
        Long count = eventCountState.value();
        eventCountState.update(count + 1);

        switch (event.getAction()) {
            case "browse" -> browseCountState.update(browseCountState.value() + 1);
            case "click", "recommend_click" -> clickCountState.update(clickCountState.value() + 1);
            case "collect" -> collectCountState.update(collectCountState.value() + 1);
            case "purchase" -> purchaseCountState.update(purchaseCountState.value() + 1);
        }

        // Track unique users
        if (!uniqueUsersState.contains(event.getUserId())) {
            uniqueUsersState.put(event.getUserId(), true);
            uniqueUserCountState.update(uniqueUserCountState.value() + 1);
        }
    }

    private void registerWindowTimer(Context ctx) throws Exception {
        Long previous = windowTimerState.value();
        if (previous != null) {
            ctx.timerService().deleteProcessingTimeTimer(previous);
        }
        long timer = ctx.timerService().currentProcessingTime() + WINDOW_SIZE_MS;
        ctx.timerService().registerProcessingTimeTimer(timer);
        windowTimerState.update(timer);
    }

    private void emitAggregation(Context ctx, Collector<String> out, long windowStart) throws Exception {
        Long eventCount = eventCountState.value();
        Long browseCount = browseCountState.value();
        Long clickCount = clickCountState.value();
        Long collectCount = collectCountState.value();
        Long purchaseCount = purchaseCountState.value();

        long uniqueUserCount = uniqueUserCountState.value() == null ? 0L : uniqueUserCountState.value();
        double conversionRate = eventCount > 0 ? (double) purchaseCount / eventCount : 0.0;

        String json = String.format(
                "{\"key\":\"%d-%d\",\"categoryId\":%d,\"windowStart\":%d,\"windowEnd\":%d,"
                        + "\"eventCount\":%d,\"browseCount\":%d,\"clickCount\":%d,"
                        + "\"collectCount\":%d,\"purchaseCount\":%d,"
                        + "\"uniqueUsers\":%d,\"conversionRate\":%.4f}",
                ctx.getCurrentKey(),
                windowStart,
                ctx.getCurrentKey(),
                windowStart,
                windowStart + WINDOW_SIZE_MS,
                eventCount,
                browseCount,
                clickCount,
                collectCount,
                purchaseCount,
                uniqueUserCount,
                conversionRate
        );

        out.collect(json);
        LOG.info("Window aggregation for category {}: events={}, users={}, conversion=%.2f%%",
                ctx.getCurrentKey(), eventCount, uniqueUserCount, conversionRate * 100);
    }

    @Override
    public void onTimer(long timestamp, OnTimerContext ctx, Collector<String> out) throws Exception {
        Long registered = windowTimerState.value();
        if (registered == null || registered != timestamp) {
            return;
        }
        Long windowStart = windowStartState.value();
        if (windowStart != null) {
            emitAggregation(ctx, out, windowStart);
            windowStartState.clear();
            eventCountState.clear();
            browseCountState.clear();
            clickCountState.clear();
            collectCountState.clear();
            purchaseCountState.clear();
            uniqueUsersState.clear();
            uniqueUserCountState.clear();
            windowTimerState.clear();
        }
    }
}

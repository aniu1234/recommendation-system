package com.recommend.flink.functions;

import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * User Interest Tracking Function (Context-Based Recommendation)
 *
 * Detects "interest events" by analyzing the sequence of user actions on a product.
 *
 * Interest Event Detection Logic:
 *   - If a user browses a product and then performs another action (click/collect/purchase)
 *     within 100 seconds, it's considered an interest event.
 *   - If action=collect occurs, the interest is confirmed and state is cleared.
 *   - If 100 seconds pass without a collect, the state is cleared (interest expired).
 *
 * State: ValueState holding the first browse timestamp for the current product.
 */
public class UserInterestFunction extends KeyedProcessFunction<String, UserBehaviorEvent, String> {

    private static final Logger LOG = LoggerFactory.getLogger(UserInterestFunction.class);
    private static final long INTEREST_WINDOW_MS = 100_000L; // 100 seconds

    private transient ValueState<Long> browseTimestampState;
    private transient ValueState<String> lastActionState;
    private transient ValueState<Long> cleanupTimerState;

    @Override
    public void open(OpenContext openContext) {
        browseTimestampState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("browse-timestamp", Long.class),
                        Duration.ofMinutes(10)));
        lastActionState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("last-action", String.class),
                        Duration.ofMinutes(10)));
        cleanupTimerState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("cleanup-timer", Long.class),
                        Duration.ofMinutes(10)));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<String> out) throws Exception {
        Long browseTimestamp = browseTimestampState.value();
        String lastAction = lastActionState.value();

        switch (event.getAction()) {
            case "browse":
                if (browseTimestamp == null) {
                    browseTimestampState.update(event.getTimestamp());
                    lastActionState.update("browse");
                    // Register cleanup timer
                    long cleanupTimer = ctx.timerService().currentProcessingTime() + INTEREST_WINDOW_MS;
                    ctx.timerService().registerProcessingTimeTimer(cleanupTimer);
                    cleanupTimerState.update(cleanupTimer);
                    LOG.debug("Started tracking interest for key: {}", ctx.getCurrentKey());
                }
                break;

            case "click":
            case "recommend_click":
                if (browseTimestamp != null) {
                    long timeDiff = event.getTimestamp() - browseTimestamp;
                    if (timeDiff >= 0 && timeDiff < INTEREST_WINDOW_MS) {
                        // Interest event detected!
                        String interestEvent = String.format(
                                "{\"key\":\"%s\",\"productId\":%d,\"type\":\"click\","
                                        + "\"eventId\":\"%s\",\"timeDiff\":%d,\"timestamp\":%d}",
                                ctx.getCurrentKey(),
                                event.getProductId(),
                                event.getEventId(),
                                timeDiff,
                                event.getTimestamp()
                        );
                        out.collect(interestEvent);
                        LOG.info("Interest event (click) for key: {} after {}ms",
                                ctx.getCurrentKey(), timeDiff);
                    }
                    lastActionState.update(event.getAction());
                }
                break;

            case "collect":
                if (browseTimestamp != null) {
                    long timeDiff = event.getTimestamp() - browseTimestamp;
                    if (timeDiff >= 0 && timeDiff < INTEREST_WINDOW_MS) {
                        String interestEvent = String.format(
                                "{\"key\":\"%s\",\"productId\":%d,\"type\":\"collect\","
                                        + "\"eventId\":\"%s\",\"timeDiff\":%d,\"timestamp\":%d}",
                                ctx.getCurrentKey(), event.getProductId(), event.getEventId(),
                                timeDiff, event.getTimestamp());
                        out.collect(interestEvent);
                        LOG.info("Interest event (collect) for key: {} after {}ms", ctx.getCurrentKey(), timeDiff);
                    }
                    clearState(ctx);
                }
                break;

            case "purchase":
                if (browseTimestamp != null) {
                    long timeDiff = event.getTimestamp() - browseTimestamp;
                    if (timeDiff >= 0 && timeDiff < INTEREST_WINDOW_MS) {
                        String interestEvent = String.format(
                                "{\"key\":\"%s\",\"productId\":%d,\"type\":\"purchase\","
                                        + "\"eventId\":\"%s\",\"timeDiff\":%d,\"timestamp\":%d}",
                                ctx.getCurrentKey(), event.getProductId(), event.getEventId(),
                                timeDiff, event.getTimestamp());
                        out.collect(interestEvent);
                        LOG.info("Interest event (purchase) for key: {} after {}ms", ctx.getCurrentKey(), timeDiff);
                    }
                    clearState(ctx);
                }
                break;

            case "dislike":
                clearState(ctx);
                break;

            default:
                break;
        }
    }

    @Override
    public void onTimer(long timestamp, OnTimerContext ctx, Collector<String> out) throws Exception {
        Long registered = cleanupTimerState.value();
        if (registered == null || registered != timestamp) {
            return;
        }
        // Interest window expired without collect - clear state
        String lastAction = lastActionState.value();
        if ("browse".equals(lastAction) || "click".equals(lastAction) || "recommend_click".equals(lastAction)) {
            // Emit expired interest (still a mild interest signal)
            String expiredEvent = String.format(
                    "{\"key\":\"%s\",\"type\":\"expired\",\"timestamp\":%d}",
                    ctx.getCurrentKey(), timestamp
            );
            out.collect(expiredEvent);
            LOG.debug("Interest expired for key: {}", ctx.getCurrentKey());
        }

        browseTimestampState.clear();
        lastActionState.clear();
        cleanupTimerState.clear();
    }

    private void clearState(Context ctx) throws Exception {
        Long cleanupTimer = cleanupTimerState.value();
        if (cleanupTimer != null) {
            ctx.timerService().deleteProcessingTimeTimer(cleanupTimer);
        }
        browseTimestampState.clear();
        lastActionState.clear();
        cleanupTimerState.clear();
    }
}

package com.recommend.flink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.configuration.ExternalizedCheckpointRetention;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecommendationSystemJobTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void configuresBoundedCheckpointing() {
        StreamExecutionEnvironment environment = StreamExecutionEnvironment.getExecutionEnvironment();

        RecommendationSystemJob.configureFaultTolerance(environment);

        assertTrue(environment.getCheckpointConfig().isCheckpointingEnabled());
        assertEquals(60_000L, environment.getCheckpointConfig().getCheckpointInterval());
        assertEquals(1, environment.getCheckpointConfig().getMaxConcurrentCheckpoints());
        assertEquals(ExternalizedCheckpointRetention.RETAIN_ON_CANCELLATION,
                environment.getCheckpointConfig().getExternalizedCheckpointRetention());
    }

    @Test
    void rejectsUnsupportedAndFutureEvents() {
        UserBehaviorEvent event = event("unknown", System.currentTimeMillis());
        assertThrows(IllegalArgumentException.class,
                () -> RecommendationSystemJob.EventParserFunction.validate(event));

        event.setAction("click");
        event.setTimestamp(System.currentTimeMillis() + 10 * 60_000L);
        assertThrows(IllegalArgumentException.class,
                () -> RecommendationSystemJob.EventParserFunction.validate(event));
    }

    @Test
    void assignsStableEventIdForLegacyPayloads() {
        UserBehaviorEvent first = new UserBehaviorEvent();
        UserBehaviorEvent second = new UserBehaviorEvent();

        RecommendationSystemJob.EventParserFunction.ensureEventId(first, "same-payload");
        RecommendationSystemJob.EventParserFunction.ensureEventId(second, "same-payload");

        assertEquals(first.getEventId(), second.getEventId());
        assertTrue(first.getEventId().matches("evt-[a-f0-9]{32}"));
    }

    @Test
    void deadLetterPayloadIsBoundedAndDiagnostic() throws Exception {
        String oversizedPayload = "x".repeat(20_000);

        String json = RecommendationSystemJob.EventParserFunction.buildDeadLetter(
                oversizedPayload, new IllegalArgumentException("bad action"));
        JsonNode deadLetter = objectMapper.readTree(json);

        assertEquals(16_384, deadLetter.get("payload").asText().length());
        assertEquals("IllegalArgumentException", deadLetter.get("errorType").asText());
        assertEquals("bad action", deadLetter.get("error").asText());
        assertTrue(deadLetter.get("failedAt").asLong() > 0);
    }

    private UserBehaviorEvent event(String action, long timestamp) {
        UserBehaviorEvent event = new UserBehaviorEvent();
        event.setEventId("evt-test");
        event.setUserId("user-test");
        event.setProductId(1);
        event.setCategoryId(1);
        event.setAction(action);
        event.setTimestamp(timestamp);
        return event;
    }
}

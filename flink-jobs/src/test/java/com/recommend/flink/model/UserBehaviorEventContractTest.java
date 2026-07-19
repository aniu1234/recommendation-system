package com.recommend.flink.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserBehaviorEventContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void deserializesCanonicalStringActionAndIgnoresProducerMetadata() throws Exception {
        String json = """
                {
                  "eventId":"evt-contract-1",
                  "userId":"user_1",
                  "productId":12,
                  "categoryId":2,
                  "action":"purchase",
                  "timestamp":1783899824178,
                  "scene":"home-feed",
                  "productName":"demo"
                }
                """;

        UserBehaviorEvent event = objectMapper.readValue(json, UserBehaviorEvent.class);

        assertEquals("user_1", event.getUserId());
        assertEquals("evt-contract-1", event.getEventId());
        assertEquals(12, event.getProductId());
        assertEquals(2, event.getCategoryId());
        assertEquals("purchase", event.getAction());
    }
}

package com.recommend.flink.sink;

import com.recommend.flink.model.UserBehaviorEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HBaseSinkTest {

    @Test
    void replayedEventsUseTheSameRawLogRow() {
        UserBehaviorEvent event = new UserBehaviorEvent();
        event.setEventId("evt-fixed");
        event.setTimestamp(1_000L);

        assertEquals(HBaseSink.eventRowKey(event), HBaseSink.eventRowKey(event));
        assertEquals("event_" + (Long.MAX_VALUE - 1_000L) + "_evt-fixed",
                HBaseSink.eventRowKey(event));
    }

    @Test
    void derivedRecordsUseDeterministicRows() throws Exception {
        assertEquals("history_user-1:2", HBaseSink.jsonRowKey("p_history",
                "{\"key\":\"user-1:2\",\"timestamp\":1000}"));
        assertEquals("interest_user-1:2_1000_click_evt-fixed", HBaseSink.jsonRowKey("u_interest",
                "{\"key\":\"user-1:2\",\"timestamp\":1000,\"type\":\"click\","
                        + "\"eventId\":\"evt-fixed\"}"));
        assertEquals("aggregation_2-1000", HBaseSink.jsonRowKey("con",
                "{\"key\":\"2-1000\",\"windowStart\":1000}"));
    }
}

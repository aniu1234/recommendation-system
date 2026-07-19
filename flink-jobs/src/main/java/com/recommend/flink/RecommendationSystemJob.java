package com.recommend.flink;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.recommend.flink.functions.*;
import com.recommend.flink.model.UserBehaviorEvent;
import com.recommend.flink.sink.HBaseSink;
import com.recommend.flink.sink.ElasticsearchLogSink;
import com.recommend.flink.sink.RedisHotProductSink;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;
import org.apache.flink.api.common.serialization.SimpleStringSchema;
import org.apache.flink.connector.base.DeliveryGuarantee;
import org.apache.flink.connector.kafka.sink.KafkaRecordSerializationSchema;
import org.apache.flink.connector.kafka.sink.KafkaSink;
import org.apache.flink.connector.kafka.source.KafkaSource;
import org.apache.flink.connector.kafka.source.enumerator.initializer.OffsetsInitializer;
import org.apache.flink.configuration.CheckpointingOptions;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.ExternalizedCheckpointRetention;
import org.apache.flink.configuration.RestartStrategyOptions;
import org.apache.flink.core.execution.CheckpointingMode;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.datastream.SingleOutputStreamOperator;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ================================================================
 *  Real-Time Recommendation System - Flink 2.0 Streaming Pipeline
 * ================================================================
 *
 * Architecture:
 *
 *   Kafka (user-behavior)
 *        |
 *        v
 *   [Deserialize & Parse JSON]
 *        |
 *        +---> [Side Output 1] HotProductFunction    --> Redis (hot list)
 *        +---> [Side Output 2] UserProfileFunction    --> HBase (user table)
 *        +---> [Side Output 3] ProductProfileFunction --> HBase (prod table)
 *        +---> [Side Output 4] UserHistoryFunction    --> HBase (p_history)
 *        +---> [Side Output 5] UserInterestFunction   --> HBase (u_interest)
 *        +---> [Side Output 6] LogAggregationFunction --> ES (log index)
 *                                              +--> HBase (con table)
 *
 * The pipeline processes 6 concurrent streaming tasks from a single Kafka source
 * using side outputs to fan out events to different processing logic.
 */
public class RecommendationSystemJob {

    private static final Logger LOG = LoggerFactory.getLogger(RecommendationSystemJob.class);

    // Kafka configuration
    private static final String KAFKA_TOPIC = "user-behavior";
    private static final String KAFKA_DLQ_TOPIC = "user-behavior-dlq";
    private static final String KAFKA_GROUP = "recommendation-system";
    private static final long EVENT_HISTORY_WINDOW_MS = Duration.ofDays(7).toMillis();
    private static final long MAX_FUTURE_SKEW_MS = Duration.ofMinutes(5).toMillis();

    // Side output tags
    private static final OutputTag<UserBehaviorEvent> HOT_PRODUCT_TAG =
            new OutputTag<UserBehaviorEvent>("hot-product") {};
    private static final OutputTag<UserBehaviorEvent> USER_PROFILE_TAG =
            new OutputTag<UserBehaviorEvent>("user-profile") {};
    private static final OutputTag<UserBehaviorEvent> PRODUCT_PROFILE_TAG =
            new OutputTag<UserBehaviorEvent>("product-profile") {};
    private static final OutputTag<UserBehaviorEvent> USER_HISTORY_TAG =
            new OutputTag<UserBehaviorEvent>("user-history") {};
    private static final OutputTag<UserBehaviorEvent> USER_INTEREST_TAG =
            new OutputTag<UserBehaviorEvent>("user-interest") {};
    private static final OutputTag<UserBehaviorEvent> LOG_AGG_TAG =
            new OutputTag<UserBehaviorEvent>("log-aggregation") {};
    private static final OutputTag<String> INVALID_EVENT_TAG =
            new OutputTag<String>("invalid-event") {};

    public static void main(String[] args) throws Exception {
        final StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();

        configureFaultTolerance(env);

        // Configure Kafka source
        String kafkaServers = System.getenv().getOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");

        KafkaSource<String> kafkaSource = KafkaSource.<String>builder()
                .setBootstrapServers(kafkaServers)
                .setTopics(KAFKA_TOPIC)
                .setGroupId(KAFKA_GROUP)
                .setStartingOffsets(OffsetsInitializer.committedOffsets(OffsetResetStrategy.EARLIEST))
                .setValueOnlyDeserializer(new SimpleStringSchema())
                .build();

        KafkaSink<String> deadLetterSink = KafkaSink.<String>builder()
                .setBootstrapServers(kafkaServers)
                .setRecordSerializer(KafkaRecordSerializationSchema.<String>builder()
                        .setTopic(KAFKA_DLQ_TOPIC)
                        .setValueSerializationSchema(new SimpleStringSchema())
                        .build())
                .setDeliveryGuarantee(DeliveryGuarantee.AT_LEAST_ONCE)
                .build();

        // Source: Read from Kafka
        DataStream<String> rawStream = env.fromSource(
                kafkaSource,
                WatermarkStrategy.forBoundedOutOfOrderness(Duration.ofSeconds(5)),
                "kafka-user-behavior-source"
        );

        // Parse JSON to UserBehaviorEvent and route to side outputs
        SingleOutputStreamOperator<UserBehaviorEvent> parsedStream = rawStream
                .process(new EventParserFunction());

        parsedStream.getSideOutput(INVALID_EVENT_TAG)
                .sinkTo(deadLetterSink)
                .name("kafka-invalid-event-dlq");

        // --- Side Output 1: Hot Product Ranking ---
        // Tumbling window of 5 minutes, compute product hot score
        parsedStream.getSideOutput(HOT_PRODUCT_TAG)
                .keyBy(UserBehaviorEvent::getProductId)
                .process(new HotProductFunction())
                .name("hot-product-ranking")
                .sinkTo(new RedisHotProductSink())
                .name("redis-hot-product-sink");

        // --- Side Output 2: User Profile Computation ---
        // Keyed state: accumulate user preferences over time
        parsedStream.getSideOutput(USER_PROFILE_TAG)
                .keyBy(UserBehaviorEvent::getUserId)
                .process(new UserProfileFunction())
                .name("user-profile-computation")
                .sinkTo(new HBaseSink<>("user"))
                .name("hbase-user-sink");

        // --- Side Output 3: Product Profile Computation ---
        parsedStream.getSideOutput(PRODUCT_PROFILE_TAG)
                .keyBy(UserBehaviorEvent::getProductId)
                .process(new ProductProfileFunction())
                .name("product-profile-computation")
                .sinkTo(new HBaseSink<>("prod"))
                .name("hbase-prod-sink");

        // --- Side Output 4: User Browsing History ---
        // For collaborative filtering - records which products each user viewed
        parsedStream.getSideOutput(USER_HISTORY_TAG)
                .keyBy(e -> e.getUserId() + ":" + e.getCategoryId())
                .process(new UserHistoryFunction())
                .name("user-history-tracking")
                .sinkTo(new HBaseSink<>("p_history"))
                .name("hbase-history-sink");

        // --- Side Output 5: User Interest Tracking ---
        // Context-based: detects interest events from action sequences
        parsedStream.getSideOutput(USER_INTEREST_TAG)
                .keyBy(e -> e.getUserId() + ":" + e.getProductId())
                .process(new UserInterestFunction())
                .name("user-interest-tracking")
                .sinkTo(new HBaseSink<>("u_interest"))
                .name("hbase-interest-sink");

        // --- Side Output 6: Log Aggregation ---
        // Raw event logging to HBase + Elasticsearch for dashboard analytics
        parsedStream.getSideOutput(LOG_AGG_TAG)
                .keyBy(UserBehaviorEvent::getCategoryId)
                .process(new LogAggregationFunction())
                .name("log-aggregation")
                .sinkTo(new HBaseSink<>("con"))
                .name("hbase-log-sink");

        parsedStream.getSideOutput(LOG_AGG_TAG)
                .sinkTo(new ElasticsearchLogSink())
                .name("es-log-sink");

        LOG.info("Starting Recommendation System Flink Pipeline...");
        env.execute("Real-Time Recommendation System v2.0");
    }

    static void configureFaultTolerance(StreamExecutionEnvironment env) {
        Configuration configuration = new Configuration();
        configuration.set(RestartStrategyOptions.RESTART_STRATEGY, "failure-rate");
        configuration.set(RestartStrategyOptions.RESTART_STRATEGY_FAILURE_RATE_MAX_FAILURES_PER_INTERVAL, 3);
        configuration.set(RestartStrategyOptions.RESTART_STRATEGY_FAILURE_RATE_FAILURE_RATE_INTERVAL, Duration.ofMinutes(5));
        configuration.set(RestartStrategyOptions.RESTART_STRATEGY_FAILURE_RATE_DELAY, Duration.ofSeconds(10));

        String checkpointDirectory = System.getenv().getOrDefault("CHECKPOINT_STORAGE", "").trim();
        if (!checkpointDirectory.isEmpty()) {
            configuration.set(CheckpointingOptions.CHECKPOINT_STORAGE, "filesystem");
            configuration.set(CheckpointingOptions.CHECKPOINTS_DIRECTORY, checkpointDirectory);
        }
        env.configure(configuration);
        env.enableCheckpointing(60_000L, CheckpointingMode.EXACTLY_ONCE);
        env.getCheckpointConfig().setMinPauseBetweenCheckpoints(30_000L);
        env.getCheckpointConfig().setCheckpointTimeout(120_000L);
        env.getCheckpointConfig().setMaxConcurrentCheckpoints(1);
        env.getCheckpointConfig().setTolerableCheckpointFailureNumber(2);
        env.getCheckpointConfig().setExternalizedCheckpointRetention(
                ExternalizedCheckpointRetention.RETAIN_ON_CANCELLATION);
    }

    /**
     * Parse raw JSON string to UserBehaviorEvent and fan out to side outputs.
     */
    public static class EventParserFunction extends ProcessFunction<String, UserBehaviorEvent> {

        private static final ObjectMapper MAPPER = new ObjectMapper();

        @Override
        public void processElement(String value, Context ctx, Collector<UserBehaviorEvent> out) {
            try {
                UserBehaviorEvent event = MAPPER.readValue(value, UserBehaviorEvent.class);
                ensureEventId(event, value);
                validate(event);

                // Main output: parsed event
                out.collect(event);

                // Fan out to all side outputs
                ctx.output(HOT_PRODUCT_TAG, event);
                ctx.output(USER_PROFILE_TAG, event);
                ctx.output(PRODUCT_PROFILE_TAG, event);
                ctx.output(USER_HISTORY_TAG, event);
                ctx.output(USER_INTEREST_TAG, event);
                ctx.output(LOG_AGG_TAG, event);

            } catch (Exception e) {
                LOG.warn("Invalid event routed to DLQ: {}", e.getMessage());
                try {
                    ctx.output(INVALID_EVENT_TAG, buildDeadLetter(value, e));
                } catch (Exception serializationFailure) {
                    LOG.error("Unable to serialize invalid event for DLQ", serializationFailure);
                }
            }
        }

        static String buildDeadLetter(String value, Exception exception) throws Exception {
            Map<String, Object> deadLetter = new LinkedHashMap<>();
            deadLetter.put("payload", value == null || value.length() <= 16_384
                    ? value
                    : value.substring(0, 16_384));
            deadLetter.put("errorType", exception.getClass().getSimpleName());
            String message = exception.getMessage() == null ? "unknown validation error" : exception.getMessage();
            deadLetter.put("error", message.length() <= 512 ? message : message.substring(0, 512));
            deadLetter.put("failedAt", System.currentTimeMillis());
            return MAPPER.writeValueAsString(deadLetter);
        }

        static void validate(UserBehaviorEvent event) {
            if (event.getEventId() == null || !event.getEventId().matches("[A-Za-z0-9_.-]{1,128}")) {
                throw new IllegalArgumentException("eventId must be a safe identifier of at most 128 characters");
            }
            if (event.getUserId() == null || event.getUserId().isBlank()) {
                throw new IllegalArgumentException("userId is required");
            }
            if (event.getProductId() <= 0 || event.getCategoryId() <= 0) {
                throw new IllegalArgumentException("productId and categoryId must be positive");
            }
            if (event.getTimestamp() <= 0) {
                throw new IllegalArgumentException("timestamp must be positive");
            }
            long now = System.currentTimeMillis();
            if (event.getTimestamp() < now - EVENT_HISTORY_WINDOW_MS
                    || event.getTimestamp() > now + MAX_FUTURE_SKEW_MS) {
                throw new IllegalArgumentException("timestamp is outside the accepted event window");
            }
            if (!java.util.Set.of("browse", "click", "collect", "purchase", "dislike", "recommend_click")
                    .contains(event.getAction())) {
                throw new IllegalArgumentException("Unsupported action: " + event.getAction());
            }
        }

        static void ensureEventId(UserBehaviorEvent event, String rawPayload) {
            if (event.getEventId() != null && !event.getEventId().isBlank()) {
                return;
            }
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(String.valueOf(rawPayload).getBytes(StandardCharsets.UTF_8));
                event.setEventId("evt-" + HexFormat.of().formatHex(digest, 0, 16));
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException("SHA-256 is unavailable", impossible);
            }
        }
    }
}

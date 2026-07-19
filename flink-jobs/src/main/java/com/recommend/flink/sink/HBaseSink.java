package com.recommend.flink.sink;

import com.recommend.flink.model.ProductProfile;
import com.recommend.flink.model.UserBehaviorEvent;
import com.recommend.flink.model.UserProfile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.api.connector.sink2.WriterInitContext;
import org.apache.hadoop.hbase.HBaseConfiguration;
import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.*;
import org.apache.hadoop.hbase.util.Bytes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.io.IOException;

/**
 * HBase Sink - Writes streaming results to HBase tables.
 *
 * Supports multiple table types:
 *   - "user"       -> User profiles (color, origin, style preferences)
 *   - "prod"       -> Product profiles (age group, gender preferences)
 *   - "p_history"  -> User browsing history (for collaborative filtering)
 *   - "u_interest" -> User interest events
 *   - "con"        -> Raw consumption logs and aggregations
 */
public class HBaseSink<T> implements Sink<T> {

    private static final Logger LOG = LoggerFactory.getLogger(HBaseSink.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String tableName;
    public HBaseSink(String tableName) {
        this.tableName = tableName;
    }

    static String eventRowKey(UserBehaviorEvent event) {
        return "event_" + (Long.MAX_VALUE - event.getTimestamp()) + "_" + event.getEventId();
    }

    static String jsonRowKey(String tableName, String json) throws IOException {
        JsonNode document = MAPPER.readTree(json);
        String key = document.path("key").asText("");
        if (key.isBlank()) {
            throw new IOException("JSON sink record is missing key");
        }
        return switch (tableName) {
            case "p_history" -> "history_" + key;
            case "u_interest" -> "interest_" + key + "_"
                    + document.path("timestamp").asLong() + "_"
                    + document.path("type").asText("unknown") + "_"
                    + document.path("eventId").asText("timer");
            case "con" -> "aggregation_" + key;
            default -> throw new IOException("Unsupported JSON sink table: " + tableName);
        };
    }

    @Override
    public SinkWriter<T> createWriter(WriterInitContext context) throws IOException {
        return new Writer<>(tableName);
    }

    private static class Writer<T> implements SinkWriter<T> {

        private final String tableName;
        private final Connection connection;
        private final BufferedMutator mutator;

        private Writer(String tableName) throws IOException {
            this.tableName = tableName;
            String quorum = System.getenv().getOrDefault("HBASE_QUORUM", "localhost");
            String port = System.getenv().getOrDefault("HBASE_PORT", "2181");

            org.apache.hadoop.conf.Configuration config = HBaseConfiguration.create();
            config.set("hbase.zookeeper.quorum", quorum);
            config.set("hbase.zookeeper.property.clientPort", port);
            config.set("hbase.client.retries.number", "3");
            config.set("hbase.client.pause", "1000");
            config.set("zookeeper.recovery.retry", "3");

            connection = ConnectionFactory.createConnection(config);

            BufferedMutatorParams params = new BufferedMutatorParams(TableName.valueOf(tableName))
                    .writeBufferSize(2 * 1024 * 1024);

            mutator = connection.getBufferedMutator(params);
            LOG.info("HBase writer initialized for table: {} (quorum={}:{})", tableName, quorum, port);
        }

        @Override
        public void write(T value, Context context) throws IOException {
            if (value == null) {
                return;
            }

            try {
                if (value instanceof UserProfile profile) {
                    writeUserProfile(profile);
                } else if (value instanceof ProductProfile profile) {
                    writeProductProfile(profile);
                } else if (value instanceof UserBehaviorEvent event) {
                    writeRawLog(event);
                } else if (value instanceof String json) {
                    writeJsonRecord(json);
                } else {
                    throw new IOException("Unsupported HBase sink value type: " + value.getClass().getName());
                }
            } catch (IOException exception) {
                throw exception;
            } catch (Exception exception) {
                throw new IOException("Failed to write to HBase table " + tableName, exception);
            }
        }

    /**
     * Write user profile to HBase 'user' table.
     * RowKey: userId
     * Columns: profile:color, profile:origin, profile:style, info:totalEvents, info:lastUpdated
     */
        private void writeUserProfile(UserProfile profile) throws Exception {
        Put put = new Put(Bytes.toBytes(profile.getUserId()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("color"),
                Bytes.toBytes(profile.getTopColor()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("origin"),
                Bytes.toBytes(profile.getTopOrigin()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("style"),
                Bytes.toBytes(profile.getTopStyle()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("colorMap"),
                Bytes.toBytes(MAPPER.writeValueAsString(profile.getColorPreferences())));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("originMap"),
                Bytes.toBytes(MAPPER.writeValueAsString(profile.getOriginPreferences())));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("styleMap"),
                Bytes.toBytes(MAPPER.writeValueAsString(profile.getStylePreferences())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("totalEvents"),
                Bytes.toBytes(String.valueOf(profile.getTotalEvents())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("lastUpdated"),
                Bytes.toBytes(String.valueOf(profile.getLastUpdated())));
        mutator.mutate(put);
    }

    /**
     * Write product profile to HBase 'prod' table.
     * RowKey: productId
     * Columns: profile:ageGroup, profile:gender, info:clickCount, info:collectCount, etc.
     */
        private void writeProductProfile(ProductProfile profile) throws Exception {
        Put put = new Put(Bytes.toBytes(String.valueOf(profile.getProductId())));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("ageGroup"),
                Bytes.toBytes(profile.getTopAgeGroup()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("gender"),
                Bytes.toBytes(profile.getTopGender()));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("ageGroupMap"),
                Bytes.toBytes(MAPPER.writeValueAsString(profile.getAgeGroupScores())));
        put.addColumn(Bytes.toBytes("profile"), Bytes.toBytes("genderMap"),
                Bytes.toBytes(MAPPER.writeValueAsString(profile.getGenderScores())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("clickCount"),
                Bytes.toBytes(String.valueOf(profile.getClickCount())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("collectCount"),
                Bytes.toBytes(String.valueOf(profile.getCollectCount())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("purchaseCount"),
                Bytes.toBytes(String.valueOf(profile.getPurchaseCount())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("hotScore"),
                Bytes.toBytes(String.valueOf(profile.getHotScore())));
        mutator.mutate(put);
    }

    /**
     * Write raw behavior log to HBase 'con' table.
     * RowKey: reverse timestamp + userId (for scan efficiency)
     */
        private void writeRawLog(UserBehaviorEvent event) throws Exception {
        String rowKey = eventRowKey(event);
        Put put = new Put(Bytes.toBytes(rowKey));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("eventId"),
                Bytes.toBytes(event.getEventId()));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("userId"),
                Bytes.toBytes(event.getUserId()));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("productId"),
                Bytes.toBytes(String.valueOf(event.getProductId())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("categoryId"),
                Bytes.toBytes(String.valueOf(event.getCategoryId())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("action"),
                Bytes.toBytes(String.valueOf(event.getAction())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("timestamp"),
                Bytes.toBytes(String.valueOf(event.getTimestamp())));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("price"),
                Bytes.toBytes(String.valueOf(event.getPrice())));
        mutator.mutate(put);
    }

    /**
     * Write JSON record (for history, interest, aggregation data).
     */
        private void writeJsonRecord(String json) throws Exception {
        Put put = new Put(Bytes.toBytes(jsonRowKey(tableName, json)));
        put.addColumn(Bytes.toBytes("info"), Bytes.toBytes("data"), Bytes.toBytes(json));
        mutator.mutate(put);
    }

        @Override
        public void flush(boolean endOfInput) throws IOException {
            mutator.flush();
        }

        @Override
        public void close() throws Exception {
            mutator.flush();
            mutator.close();
            connection.close();
            LOG.info("HBase writer closed for table: {}", tableName);
        }
    }
}

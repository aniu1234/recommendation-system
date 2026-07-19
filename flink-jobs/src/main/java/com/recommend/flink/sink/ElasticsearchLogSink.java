package com.recommend.flink.sink;

import com.recommend.flink.model.UserBehaviorEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.api.connector.sink2.WriterInitContext;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.message.BasicHeader;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Elasticsearch Sink for Behavior Logs
 *
 * Indexes every user behavior event to Elasticsearch for:
 *   - Full-text search of user actions
 *   - Aggregation queries for analytics dashboard
 *   - Historical trend analysis
 *
 * Index pattern: behavior-logs-yyyy.MM.dd (daily rotation)
 */
public class ElasticsearchLogSink implements Sink<UserBehaviorEvent> {

    @Override
    public SinkWriter<UserBehaviorEvent> createWriter(WriterInitContext context) {
        return new Writer();
    }

    private static class Writer implements SinkWriter<UserBehaviorEvent> {

        private static final Logger LOG = LoggerFactory.getLogger(Writer.class);
        private static final ObjectMapper MAPPER = new ObjectMapper();
        private final CloseableHttpClient httpClient = HttpClients.createDefault();
        private final String esHost = System.getenv().getOrDefault("ES_HOST", "localhost");
        private final int esPort = Integer.parseInt(System.getenv().getOrDefault("ES_PORT", "9200"));
        private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy.MM.dd");

        private Writer() {
            LOG.info("Elasticsearch behavior writer initialized for {}:{}", esHost, esPort);
        }

        @Override
        public void write(UserBehaviorEvent event, Context context) throws IOException {
            String indexName = "behavior-logs-" + dateFormat.format(new Date(event.getTimestamp()));
            String url = String.format("http://%s:%d/%s/_doc/%s",
                    esHost, esPort, indexName, event.getEventId());
            String json = buildDocument(event);

            HttpPut httpPut = new HttpPut(url);
            httpPut.setHeader(new BasicHeader("Content-Type", "application/json"));
            httpPut.setEntity(new StringEntity(json, "UTF-8"));

            try (CloseableHttpResponse response = httpClient.execute(httpPut)) {
                int status = response.getStatusLine().getStatusCode();
                if (status < 200 || status >= 300) {
                    throw new IOException("Elasticsearch returned HTTP " + status);
                }
            }

            LOG.debug("Indexed event to ES: user={}, product={}, action={}",
                    event.getUserId(), event.getProductId(), event.getAction());
        }

        private String buildDocument(UserBehaviorEvent event) throws IOException {
            Map<String, Object> document = new LinkedHashMap<>();
            document.put("eventId", event.getEventId());
            document.put("userId", event.getUserId());
            document.put("productId", event.getProductId());
            document.put("categoryId", event.getCategoryId());
            document.put("action", event.getAction());
            document.put("timestamp", event.getTimestamp());
            document.put("color", event.getColor());
            document.put("origin", event.getOrigin());
            document.put("style", event.getStyle());
            document.put("ageGroup", event.getAgeGroup());
            document.put("gender", event.getGender());
            document.put("price", event.getPrice());
            document.put("@timestamp", Instant.ofEpochMilli(event.getTimestamp()).toString());
            return MAPPER.writeValueAsString(document);
        }

        @Override
        public void flush(boolean endOfInput) {
            // HTTP writes are synchronous.
        }

        @Override
        public void close() throws IOException {
            httpClient.close();
        }
    }
}

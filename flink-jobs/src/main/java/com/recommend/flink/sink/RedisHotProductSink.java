package com.recommend.flink.sink;

import com.recommend.flink.model.HotProduct;
import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.api.connector.sink2.WriterInitContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.Pipeline;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Redis Sink for Hot Product Ranking
 *
 * Maintains the real-time hot product list in Redis using sorted sets.
 *
 * Redis Structure:
 *   - Key: "hot:products" (sorted set, score = hot score)
 *   - Key: "hot:products:{categoryId}" (per-category hot list)
 *   - Key: "hot:products:detail:{productId}" (hash with detail metrics)
 *   - Key: "hot:timestamp" (latest update timestamp)
 *
 * The backend API reads these keys to serve the hot product list to users.
 */
public class RedisHotProductSink implements Sink<HotProduct> {

    @Override
    public SinkWriter<HotProduct> createWriter(WriterInitContext context) throws IOException {
        return new Writer();
    }

    private static class Writer implements SinkWriter<HotProduct> {

        private static final Logger LOG = LoggerFactory.getLogger(Writer.class);
        private final String redisHost;
        private final int redisPort;
        private final long hotListTtlSeconds;
        private Jedis jedis;

        private Writer() throws IOException {
            redisHost = System.getenv().getOrDefault("REDIS_HOST", "localhost");
            redisPort = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
            hotListTtlSeconds = Long.parseLong(System.getenv().getOrDefault("HOT_LIST_TTL_SECONDS", "7200"));
            connect();
            LOG.info("Redis hot-product writer connected to {}:{}", redisHost, redisPort);
        }

        private void connect() throws IOException {
            try {
                jedis = new Jedis(redisHost, redisPort, 5000);
                jedis.connect();
            } catch (Exception exception) {
                throw new IOException("Unable to connect to Redis at " + redisHost + ":" + redisPort, exception);
            }
        }

        @Override
        public void write(HotProduct product, Context context) throws IOException {
            Pipeline pipeline = jedis.pipelined();

            String productIdStr = String.valueOf(product.getProductId());

            // 1. Update global hot list (sorted set)
            pipeline.zadd("hot:products", product.getScore(), productIdStr);

            // 2. Update category-specific hot list
            String categoryKey = "hot:products:" + product.getCategoryId();
            pipeline.zadd(categoryKey, product.getScore(), productIdStr);

            // 3. Store product detail in hash
            String detailKey = "hot:products:detail:" + productIdStr;
            Map<String, String> detail = new HashMap<>();
            detail.put("productId", productIdStr);
            detail.put("categoryId", String.valueOf(product.getCategoryId()));
            detail.put("score", String.valueOf(product.getScore()));
            detail.put("windowEnd", String.valueOf(product.getWindowEnd()));
            detail.put("updatedAt", String.valueOf(System.currentTimeMillis()));
            pipeline.hset(detailKey, detail);

            // 4. Update timestamp
            pipeline.set("hot:timestamp", String.valueOf(System.currentTimeMillis()));

            // 5. Trim sorted sets to top 100
            pipeline.zremrangeByRank("hot:products", 0, -101);
            pipeline.zremrangeByRank(categoryKey, 0, -101);
            pipeline.expire("hot:products", hotListTtlSeconds);
            pipeline.expire(categoryKey, hotListTtlSeconds);
            pipeline.expire(detailKey, hotListTtlSeconds);

            pipeline.sync();

            LOG.debug("Updated hot product {} score={} in Redis", product.getProductId(), product.getScore());
        }

        @Override
        public void flush(boolean endOfInput) {
            // Each Redis pipeline is synchronized in write().
        }

        @Override
        public void close() {
            if (jedis != null) {
                jedis.close();
            }
        }
    }
}

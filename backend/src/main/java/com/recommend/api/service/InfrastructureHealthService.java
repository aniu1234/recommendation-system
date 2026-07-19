package com.recommend.api.service;

import org.apache.hadoop.hbase.client.Connection;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Socket;

@Service
public class InfrastructureHealthService {

    private final ObjectProvider<Connection> hbaseConnectionProvider;

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String kafkaServers;

    @Value("${hbase.zookeeper.quorum:localhost}")
    private String hbaseQuorum;

    @Value("${hbase.zookeeper.port:2181}")
    private int hbasePort;

    @Value("${spring.elasticsearch.uris:http://localhost:9200}")
    private String elasticsearchUri;

    @Value("${recommendation.infra.flink-rest-host:localhost}")
    private String flinkHost;

    @Value("${recommendation.infra.flink-rest-port:8081}")
    private int flinkPort;

    @Value("${recommendation.infra.kafka.enabled:false}")
    private boolean kafkaEnabled;

    @Value("${recommendation.infra.redis.enabled:false}")
    private boolean redisEnabled;

    @Value("${recommendation.infra.hbase.enabled:false}")
    private boolean hbaseEnabled;

    @Value("${recommendation.infra.elasticsearch.enabled:false}")
    private boolean elasticsearchEnabled;

    private volatile HealthSnapshot cached = new HealthSnapshot(false, false, false, false, false, 0);

    public InfrastructureHealthService(ObjectProvider<Connection> hbaseConnectionProvider) {
        this.hbaseConnectionProvider = hbaseConnectionProvider;
    }

    public HealthSnapshot snapshot() {
        long now = System.currentTimeMillis();
        HealthSnapshot current = cached;
        if (current.expiresAt() > now) {
            return current;
        }
        synchronized (this) {
            if (cached.expiresAt() > now) {
                return cached;
            }
            String[] kafkaAddress = address(kafkaServers, 9092);
            String[] esAddress = address(elasticsearchUri, 9200);
            Connection hbaseConnection = hbaseConnectionProvider.getIfAvailable();
            cached = new HealthSnapshot(
                    redisEnabled && reachable(redisHost, redisPort),
                    kafkaEnabled && reachable(kafkaAddress[0], Integer.parseInt(kafkaAddress[1])),
                    hbaseEnabled && hbaseConnection != null && !hbaseConnection.isClosed()
                            && reachable(hbaseQuorum, hbasePort),
                    elasticsearchEnabled && reachable(esAddress[0], Integer.parseInt(esAddress[1])),
                    kafkaEnabled && reachable(flinkHost, flinkPort),
                    now + 5_000L
            );
            return cached;
        }
    }

    private boolean reachable(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 250);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String[] address(String value, int defaultPort) {
        String first = value.split(",")[0]
                .replace("http://", "")
                .replace("https://", "")
                .replace("PLAINTEXT://", "");
        int slash = first.indexOf('/');
        if (slash >= 0) {
            first = first.substring(0, slash);
        }
        int colon = first.lastIndexOf(':');
        return colon > 0
                ? new String[]{first.substring(0, colon), first.substring(colon + 1)}
                : new String[]{first, String.valueOf(defaultPort)};
    }

    public record HealthSnapshot(boolean redis, boolean kafka, boolean hbase, boolean elasticsearch,
                                 boolean flink, long expiresAt) {
    }
}

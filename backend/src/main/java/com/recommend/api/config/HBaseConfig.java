package com.recommend.api.config;

import org.apache.hadoop.hbase.HBaseConfiguration;
import org.apache.hadoop.hbase.client.Connection;
import org.apache.hadoop.hbase.client.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * HBase Configuration
 */
@Configuration
@ConditionalOnProperty(name = "recommendation.infra.hbase.enabled", havingValue = "true")
public class HBaseConfig {

    private static final Logger LOG = LoggerFactory.getLogger(HBaseConfig.class);

    @Value("${hbase.zookeeper.quorum:localhost}")
    private String quorum;

    @Value("${hbase.zookeeper.port:2181}")
    private String port;

    private Connection hbaseConnection;

    @Bean
    public Connection hbaseConnection() throws IOException {
        org.apache.hadoop.conf.Configuration config = HBaseConfiguration.create();
        config.set("hbase.zookeeper.quorum", quorum);
        config.set("hbase.zookeeper.property.clientPort", port);
        config.set("hbase.client.retries.number", "3");
        config.set("hbase.client.operation.timeout", "30000");
        config.set("hbase.rpc.timeout", "20000");

        LOG.info("Connecting to HBase at {}:{}", quorum, port);
        hbaseConnection = ConnectionFactory.createConnection(config);
        LOG.info("HBase connection established");
        return hbaseConnection;
    }

    @PreDestroy
    public void close() throws IOException {
        if (hbaseConnection != null && !hbaseConnection.isClosed()) {
            hbaseConnection.close();
            LOG.info("HBase connection closed");
        }
    }
}

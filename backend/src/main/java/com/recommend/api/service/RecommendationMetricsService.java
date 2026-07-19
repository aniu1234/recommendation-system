package com.recommend.api.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

@Service
public class RecommendationMetricsService {

    private static final int MAX_LATENCY_SAMPLES = 2_048;

    private final LongAdder requestCount = new LongAdder();
    private final LongAdder cacheHitCount = new LongAdder();
    private final LongAdder totalLatencyMs = new LongAdder();
    private final ConcurrentLinkedDeque<Long> latencySamples = new ConcurrentLinkedDeque<>();
    private final AtomicInteger latencySampleCount = new AtomicInteger();

    public void record(long latencyMs, boolean cacheHit) {
        long boundedLatency = Math.max(0L, latencyMs);
        requestCount.increment();
        totalLatencyMs.add(boundedLatency);
        if (cacheHit) {
            cacheHitCount.increment();
        }
        latencySamples.addLast(boundedLatency);
        int size = latencySampleCount.incrementAndGet();
        while (size > MAX_LATENCY_SAMPLES) {
            if (latencySamples.pollFirst() != null) {
                size = latencySampleCount.decrementAndGet();
            } else {
                latencySampleCount.set(0);
                break;
            }
        }
    }

    public Snapshot snapshot() {
        long requests = requestCount.sum();
        long hits = cacheHitCount.sum();
        List<Long> sorted = new ArrayList<>(latencySamples);
        sorted.sort(Comparator.naturalOrder());
        long p95 = sorted.isEmpty() ? 0L : sorted.get(Math.max(0, (int) Math.ceil(sorted.size() * 0.95) - 1));
        return new Snapshot(
                requests,
                hits,
                requests == 0 ? 0.0 : (double) hits / requests,
                requests == 0 ? 0.0 : (double) totalLatencyMs.sum() / requests,
                p95);
    }

    public record Snapshot(long requestCount, long cacheHitCount, double cacheHitRate,
                           double averageLatencyMs, long p95LatencyMs) {
    }
}

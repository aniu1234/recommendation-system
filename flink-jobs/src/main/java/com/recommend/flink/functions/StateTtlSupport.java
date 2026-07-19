package com.recommend.flink.functions;

import org.apache.flink.api.common.state.ListStateDescriptor;
import org.apache.flink.api.common.state.MapStateDescriptor;
import org.apache.flink.api.common.state.StateDescriptor;
import org.apache.flink.api.common.state.StateTtlConfig;
import org.apache.flink.api.common.state.ValueStateDescriptor;

import java.time.Duration;

final class StateTtlSupport {

    private StateTtlSupport() {
    }

    static <T> ValueStateDescriptor<T> withTtl(ValueStateDescriptor<T> descriptor, Duration ttl) {
        enable(descriptor, ttl);
        return descriptor;
    }

    static <T> ListStateDescriptor<T> withTtl(ListStateDescriptor<T> descriptor, Duration ttl) {
        enable(descriptor, ttl);
        return descriptor;
    }

    static <K, V> MapStateDescriptor<K, V> withTtl(MapStateDescriptor<K, V> descriptor, Duration ttl) {
        enable(descriptor, ttl);
        return descriptor;
    }

    private static void enable(StateDescriptor<?, ?> descriptor, Duration ttl) {
        descriptor.enableTimeToLive(StateTtlConfig.newBuilder(ttl)
                .setUpdateType(StateTtlConfig.UpdateType.OnCreateAndWrite)
                .setStateVisibility(StateTtlConfig.StateVisibility.NeverReturnExpired)
                .cleanupFullSnapshot()
                .build());
    }
}

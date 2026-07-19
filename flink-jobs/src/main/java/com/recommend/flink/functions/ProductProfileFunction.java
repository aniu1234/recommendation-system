package com.recommend.flink.functions;

import com.recommend.flink.model.ProductProfile;
import com.recommend.flink.model.UserBehaviorEvent;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * Product Profile Computation Function
 *
 * Maintains a product profile in keyed state, tracking:
 *   - Which age groups prefer this product
 *   - Which genders prefer this product
 *   - Click/collect/purchase counts
 *   - Hot score (for ranking)
 *
 * This data feeds the cosine similarity computation for tag-based recommendations.
 */
public class ProductProfileFunction extends KeyedProcessFunction<Integer, UserBehaviorEvent, ProductProfile> {

    private static final Logger LOG = LoggerFactory.getLogger(ProductProfileFunction.class);

    private transient ValueState<ProductProfile> profileState;

    @Override
    public void open(OpenContext openContext) {
        profileState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("product-profile-state", ProductProfile.class),
                        Duration.ofDays(30)));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<ProductProfile> out) throws Exception {
        ProductProfile profile = profileState.value();
        if (profile == null) {
            profile = new ProductProfile(event.getProductId());
            LOG.info("Creating new profile for product: {}", event.getProductId());
        }

        // Update profile
        profile.update(event);

        // Save state
        profileState.update(profile);

        // Emit to HBase
        out.collect(profile);

        LOG.debug("Product {} profile: ageGroup={}, gender={}, clicks={}, collects={}, purchases={}, score={}",
                event.getProductId(),
                profile.getTopAgeGroup(),
                profile.getTopGender(),
                profile.getClickCount(),
                profile.getCollectCount(),
                profile.getPurchaseCount(),
                profile.getHotScore());
    }
}

package com.recommend.flink.functions;

import com.recommend.flink.model.UserBehaviorEvent;
import com.recommend.flink.model.UserProfile;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.functions.OpenContext;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * User Profile Computation Function
 *
 * Maintains a persistent user profile in keyed state, updated with each behavior event.
 * Tracks preferences across three dimensions:
 *   - Color preference (weighted by action type)
 *   - Origin preference (weighted by action type)
 *   - Style preference (weighted by action type)
 *
 * The profile is written to HBase for the recommendation engine to use
 * when re-ranking the hot product list and computing tag-based recommendations.
 *
 * Action weights: browse=1, click=2, collect=5, purchase=10, recommend_click=3
 */
public class UserProfileFunction extends KeyedProcessFunction<String, UserBehaviorEvent, UserProfile> {

    private static final Logger LOG = LoggerFactory.getLogger(UserProfileFunction.class);

    private transient ValueState<UserProfile> profileState;

    @Override
    public void open(OpenContext openContext) {
        profileState = getRuntimeContext().getState(
                StateTtlSupport.withTtl(
                        new ValueStateDescriptor<>("user-profile-state", UserProfile.class),
                        Duration.ofDays(30)));
    }

    @Override
    public void processElement(UserBehaviorEvent event, Context ctx, Collector<UserProfile> out) throws Exception {
        UserProfile profile = profileState.value();
        if (profile == null) {
            profile = new UserProfile(event.getUserId());
            LOG.info("Creating new profile for user: {}", event.getUserId());
        }

        // Update profile with this event
        profile.update(event);

        // Save state
        profileState.update(profile);

        // Emit updated profile to HBase sink
        out.collect(profile);

        LOG.debug("User {} profile updated: color={}, origin={}, style={}, events={}",
                event.getUserId(),
                profile.getTopColor(),
                profile.getTopOrigin(),
                profile.getTopStyle(),
                profile.getTotalEvents());
    }
}

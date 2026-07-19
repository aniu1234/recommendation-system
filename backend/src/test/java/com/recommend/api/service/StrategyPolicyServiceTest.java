package com.recommend.api.service;

import com.recommend.api.model.dto.StrategyPolicyUpdateRequest;
import com.recommend.api.model.vo.StrategyPolicyVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StrategyPolicyServiceTest {

    private StrategyPolicyService service;

    @BeforeEach
    void setUp() {
        service = new StrategyPolicyService();
        ReflectionTestUtils.setField(service, "defaultHotWeight", 0.34);
        ReflectionTestUtils.setField(service, "defaultCfWeight", 0.24);
        ReflectionTestUtils.setField(service, "defaultProfileWeight", 0.26);
        ReflectionTestUtils.setField(service, "defaultVectorWeight", 0.16);
        ReflectionTestUtils.setField(service, "defaultCacheTtl", 300);
        service.init();
    }

    @Test
    void publishesImmutableVersionAndArchivesPreviousPolicy() {
        StrategyPolicyVO published = service.publish(validRequest());

        assertThat(published.getVersion()).isEqualTo("POL-0002");
        assertThat(published.getStatus()).isEqualTo("active");
        assertThat(service.getHistory()).hasSize(2);
        assertThat(service.getHistory())
                .filteredOn(item -> item.getVersion().equals("POL-0001"))
                .allMatch(item -> item.getStatus().equals("archived"));
    }

    @Test
    void rejectsWeightsThatDoNotAddUpToOne() {
        StrategyPolicyUpdateRequest request = validRequest();
        request.setVectorWeight(0.10);

        assertThatThrownBy(() -> service.publish(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("add up to 1.0");
    }

    @Test
    void rejectsNonFinitePolicyNumbers() {
        StrategyPolicyUpdateRequest request = validRequest();
        request.setHotWeight(Double.NaN);

        assertThatThrownBy(() -> service.publish(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hotWeight");
    }

    @Test
    void rollbackCreatesANewVersionInsteadOfOverwritingHistory() {
        service.publish(validRequest());
        StrategyPolicyVO rolledBack = service.rollback("POL-0001", "tester");

        assertThat(rolledBack.getVersion()).isEqualTo("POL-0003");
        assertThat(rolledBack.getNotes()).contains("POL-0001");
        assertThat(service.getHistory()).hasSize(3);
    }

    private StrategyPolicyUpdateRequest validRequest() {
        return StrategyPolicyUpdateRequest.builder()
                .name("test policy")
                .hotWeight(0.30)
                .cfWeight(0.20)
                .profileWeight(0.30)
                .vectorWeight(0.20)
                .businessBoost(0.08)
                .explorationRate(0.10)
                .diversityPenalty(0.25)
                .maxPerCategory(2)
                .filterInteracted(true)
                .candidateMultiplier(3)
                .cacheTtlSeconds(300)
                .modelVersion("ranker-test-v1")
                .notes("test")
                .operator("tester")
                .build();
    }
}

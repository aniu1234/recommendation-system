package com.recommend.api.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class AdminTokenFilterTest {

    private AdminTokenFilter filter;

    @BeforeEach
    void setUp() {
        filter = new AdminTokenFilter();
        ReflectionTestUtils.setField(filter, "enabled", true);
        ReflectionTestUtils.setField(filter, "adminToken", "test-secret");
        filter.validateConfiguration();
    }

    @Test
    void rejectsProtectedMutationWithoutToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/engine/policy/publish");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void acceptsProtectedMutationWithToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/engine/policy/publish");
        request.addHeader("X-Admin-Token", "test-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
    }
}

package com.example.learning.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.CorsFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CorsConfigTest {

    @Test
    void allowsAuthorizedHeadProbesFromConfiguredFrontendOrigins() throws Exception {
        CorsFilter filter = new CorsConfig("http://127.0.0.1:5173").corsFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/resources/courseware/demo.mp4");
        request.addHeader("Origin", "http://127.0.0.1:5173");
        request.addHeader("Access-Control-Request-Method", "HEAD");
        request.addHeader("Access-Control-Request-Headers", "authorization");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, mock(FilterChain.class));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo("http://127.0.0.1:5173");
        assertThat(response.getHeader("Access-Control-Allow-Methods")).contains("HEAD");
        assertThat(response.getHeader("Access-Control-Allow-Headers")).containsIgnoringCase("authorization");
    }
}

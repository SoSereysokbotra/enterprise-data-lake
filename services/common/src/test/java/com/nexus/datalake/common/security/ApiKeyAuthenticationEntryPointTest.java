package com.nexus.datalake.common.security;

import java.nio.charset.StandardCharsets;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyAuthenticationEntryPointTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void writesAnRfc7807UnauthorizedResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/claims");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ApiKeyAuthenticationEntryPoint(this.objectMapper).commence(request, response,
                new InsufficientAuthenticationException("missing key"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("ApiKey");

        JsonNode problem = this.objectMapper.readTree(response.getContentAsByteArray());
        // Spring Framework 7 omits type when it is about:blank (RFC 9457 §3.1.1: absent means about:blank).
        assertThat(problem.has("type")).isFalse();
        assertThat(problem.get("title").asText()).isEqualTo("Unauthorized");
        assertThat(problem.get("status").asInt()).isEqualTo(401);
        assertThat(problem.get("detail").asText()).isEqualTo("A valid API key is required.");
        assertThat(problem.get("instance").asText()).isEqualTo("/v1/claims");
        assertThat(problem.toString()).doesNotContain("missing key");
    }
}

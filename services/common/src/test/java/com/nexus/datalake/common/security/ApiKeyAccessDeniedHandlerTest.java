package com.nexus.datalake.common.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyAccessDeniedHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void writesAnRfc7807ForbiddenResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/policies");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ApiKeyAccessDeniedHandler(this.objectMapper).handle(request, response,
                new AccessDeniedException("role mismatch"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

        JsonNode problem = this.objectMapper.readTree(response.getContentAsByteArray());
        assertThat(problem.get("title").asText()).isEqualTo("Forbidden");
        assertThat(problem.get("status").asInt()).isEqualTo(403);
        assertThat(problem.get("detail").asText()).isEqualTo("The API key does not grant access to this resource.");
        assertThat(problem.get("instance").asText()).isEqualTo("/v1/policies");
    }
}

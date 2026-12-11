package com.nexus.datalake.common.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Returns {@code 403 Forbidden} as problem+json when the authenticated API key does not
 * hold the role an endpoint requires.
 */
public class ApiKeyAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemDetailResponseWriter responseWriter;

    public ApiKeyAccessDeniedHandler(ObjectMapper objectMapper) {
        this.responseWriter = new ProblemDetailResponseWriter(objectMapper);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        this.responseWriter.write(response, HttpStatus.FORBIDDEN, "Forbidden",
                "The API key does not grant access to this resource.", request.getRequestURI());
    }
}

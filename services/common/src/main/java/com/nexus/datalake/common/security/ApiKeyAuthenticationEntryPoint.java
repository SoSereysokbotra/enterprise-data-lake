package com.nexus.datalake.common.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * Returns {@code 401 Unauthorized} as problem+json when an API key is missing,
 * malformed or unknown.
 */
public class ApiKeyAuthenticationEntryPoint implements AuthenticationEntryPoint {

    static final String CHALLENGE = "ApiKey";

    private final ProblemDetailResponseWriter responseWriter;

    public ApiKeyAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.responseWriter = new ProblemDetailResponseWriter(objectMapper);
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authenticationException) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE);
        this.responseWriter.write(response, HttpStatus.UNAUTHORIZED, "Unauthorized",
                "A valid API key is required.", request.getRequestURI());
    }
}

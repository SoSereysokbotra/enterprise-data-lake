package com.nexus.datalake.common.error;

import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * Exception that carries the HTTP status and the RFC 7807 (problem+json) title that
 * {@link ApiExceptionHandler} should use. Services throw it for expected failures such
 * as an unknown customer or an invalid state transition.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    private final String title;

    public ApiException(HttpStatus status, String detail) {
        this(status, status.getReasonPhrase(), detail, null);
    }

    public ApiException(HttpStatus status, String title, String detail) {
        this(status, title, detail, null);
    }

    public ApiException(HttpStatus status, String title, String detail, @Nullable Throwable cause) {
        super(detail, cause);
        this.status = status;
        this.title = title;
    }

    public HttpStatus getStatus() {
        return this.status;
    }

    public String getTitle() {
        return this.title;
    }
}

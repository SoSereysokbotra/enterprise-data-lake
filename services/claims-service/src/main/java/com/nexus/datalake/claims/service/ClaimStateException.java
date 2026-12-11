package com.nexus.datalake.claims.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

/** 409 Conflict: the claim's current status does not allow the request. */
public class ClaimStateException extends ApiException {

    public ClaimStateException(String detail) {
        super(HttpStatus.CONFLICT, "Invalid claim state", detail);
    }
}

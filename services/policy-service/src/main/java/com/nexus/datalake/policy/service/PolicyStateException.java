package com.nexus.datalake.policy.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

/**
 * 409 Conflict: the request is valid, but the policy's current state does not allow it.
 */
public class PolicyStateException extends ApiException {

    public PolicyStateException(String detail) {
        super(HttpStatus.CONFLICT, "Invalid policy state", detail);
    }
}

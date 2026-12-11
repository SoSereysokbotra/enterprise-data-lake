package com.nexus.datalake.claims.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

/**
 * 422 Unprocessable Content: the request is well-formed, but breaks a business rule that
 * depends on stored data or the current date, e.g. approving more than was claimed.
 */
public class ClaimRuleException extends ApiException {

    public ClaimRuleException(String detail) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Claim rule violated", detail);
    }
}

package com.nexus.datalake.claims.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

public class ClaimNotFoundException extends ApiException {

    public ClaimNotFoundException(String claimId) {
        super(HttpStatus.NOT_FOUND, "Claim not found", "Claim " + claimId + " does not exist");
    }
}

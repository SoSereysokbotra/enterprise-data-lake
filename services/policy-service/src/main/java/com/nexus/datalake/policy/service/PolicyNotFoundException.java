package com.nexus.datalake.policy.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

public class PolicyNotFoundException extends ApiException {

    public PolicyNotFoundException(long policyId) {
        super(HttpStatus.NOT_FOUND, "Policy not found", "Policy " + policyId + " does not exist");
    }
}

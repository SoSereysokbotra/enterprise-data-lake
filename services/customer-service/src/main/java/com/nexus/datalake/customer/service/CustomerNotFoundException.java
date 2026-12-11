package com.nexus.datalake.customer.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

public class CustomerNotFoundException extends ApiException {

    public CustomerNotFoundException(long customerId) {
        super(HttpStatus.NOT_FOUND, "Customer not found", "Customer " + customerId + " does not exist");
    }
}

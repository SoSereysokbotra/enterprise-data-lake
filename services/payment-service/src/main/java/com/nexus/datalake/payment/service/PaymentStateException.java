package com.nexus.datalake.payment.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

/**
 * 409 Conflict: the request is valid, but the payment's current state does not allow it,
 * e.g. completing a payment twice (§4.7).
 */
public class PaymentStateException extends ApiException {

    public PaymentStateException(String detail) {
        super(HttpStatus.CONFLICT, "Invalid payment state", detail);
    }
}

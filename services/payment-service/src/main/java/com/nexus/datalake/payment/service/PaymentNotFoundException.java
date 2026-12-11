package com.nexus.datalake.payment.service;

import com.nexus.datalake.common.error.ApiException;

import org.springframework.http.HttpStatus;

public class PaymentNotFoundException extends ApiException {

    public PaymentNotFoundException(long paymentId) {
        super(HttpStatus.NOT_FOUND, "Payment not found", "Payment " + paymentId + " does not exist");
    }
}

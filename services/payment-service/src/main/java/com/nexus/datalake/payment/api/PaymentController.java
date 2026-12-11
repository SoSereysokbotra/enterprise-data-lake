package com.nexus.datalake.payment.api;

import java.net.URI;

import jakarta.validation.Valid;

import com.nexus.datalake.payment.domain.Payment;
import com.nexus.datalake.payment.service.PaymentService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Payment API v1 (spec §4.7). Every endpoint requires the {@code simulator} API key. A
 * transition the lifecycle does not allow (e.g. completing twice) is {@code 409 Conflict}.
 */
@RestController
@RequestMapping("/v1/payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> bill(@Valid @RequestBody BillPaymentRequest request) {
        Payment payment = this.service.bill(request.policyId(), request.customerId(), request.amount(),
                request.dueDate());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(payment.getPaymentId())
                .toUri();
        return ResponseEntity.created(location).body(PaymentResponse.from(payment));
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse get(@PathVariable long paymentId) {
        return PaymentResponse.from(this.service.get(paymentId));
    }

    @PostMapping("/{paymentId}/complete")
    public PaymentResponse complete(@PathVariable long paymentId,
            @Valid @RequestBody CompletePaymentRequest request) {
        return PaymentResponse.from(this.service.complete(paymentId, request.method()));
    }

    @PostMapping("/{paymentId}/fail")
    public PaymentResponse fail(@PathVariable long paymentId) {
        return PaymentResponse.from(this.service.fail(paymentId));
    }

    @PostMapping("/{paymentId}/refund")
    public PaymentResponse refund(@PathVariable long paymentId) {
        return PaymentResponse.from(this.service.refund(paymentId));
    }
}

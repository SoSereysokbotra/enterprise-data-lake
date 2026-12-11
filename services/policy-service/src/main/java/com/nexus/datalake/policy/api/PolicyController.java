package com.nexus.datalake.policy.api;

import java.net.URI;

import jakarta.validation.Valid;

import com.nexus.datalake.policy.domain.Policy;
import com.nexus.datalake.policy.service.PolicyService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Policy API v1 (spec §4.7). Every endpoint requires the {@code simulator} API key. A
 * transition the lifecycle does not allow is {@code 409 Conflict}.
 */
@RestController
@RequestMapping("/v1/policies")
public class PolicyController {

    private final PolicyService service;

    public PolicyController(PolicyService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PolicyResponse> create(@Valid @RequestBody CreatePolicyRequest request) {
        Policy policy = this.service.create(request.toNewPolicy());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(policy.getPolicyId())
                .toUri();
        return ResponseEntity.created(location).body(PolicyResponse.from(policy));
    }

    @GetMapping("/{policyId}")
    public PolicyResponse get(@PathVariable long policyId) {
        return PolicyResponse.from(this.service.get(policyId));
    }

    @PostMapping("/{policyId}/activate")
    public PolicyResponse activate(@PathVariable long policyId) {
        return PolicyResponse.from(this.service.activate(policyId));
    }

    @PostMapping("/{policyId}/lapse")
    public PolicyResponse lapse(@PathVariable long policyId) {
        return PolicyResponse.from(this.service.lapse(policyId));
    }

    @PostMapping("/{policyId}/cancel")
    public PolicyResponse cancel(@PathVariable long policyId) {
        return PolicyResponse.from(this.service.cancel(policyId));
    }

    @PostMapping("/{policyId}/expire")
    public PolicyResponse expire(@PathVariable long policyId) {
        return PolicyResponse.from(this.service.expire(policyId));
    }
}

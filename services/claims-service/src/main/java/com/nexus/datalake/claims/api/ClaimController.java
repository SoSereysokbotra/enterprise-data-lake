package com.nexus.datalake.claims.api;

import java.net.URI;

import jakarta.validation.Valid;

import com.nexus.datalake.claims.domain.Claim;
import com.nexus.datalake.claims.domain.Claim.Adjuster;
import com.nexus.datalake.claims.service.ClaimService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Claims write API v1 (spec §4.7). Every endpoint requires the {@code simulator} API key.
 * A transition the lifecycle does not allow is 409; approving more than was claimed or
 * filing a future incident is 422. The extraction API ({@code GET /v1/claims}) is M2.
 */
@RestController
@RequestMapping("/v1/claims")
public class ClaimController {

    private final ClaimService service;

    public ClaimController(ClaimService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ClaimResponse> file(@Valid @RequestBody FileClaimRequest request) {
        Claim claim = this.service.file(request.toNewClaim());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(claim.claimId())
                .toUri();
        return ResponseEntity.created(location).body(ClaimResponse.from(claim));
    }

    @GetMapping("/{claimId}")
    public ClaimResponse get(@PathVariable String claimId) {
        return ClaimResponse.from(this.service.get(claimId));
    }

    @PostMapping("/{claimId}/review")
    public ClaimResponse review(@PathVariable String claimId, @Valid @RequestBody ReviewClaimRequest request) {
        return ClaimResponse.from(this.service.review(claimId,
                new Adjuster(request.adjusterId(), request.adjusterName())));
    }

    @PostMapping("/{claimId}/approve")
    public ClaimResponse approve(@PathVariable String claimId, @Valid @RequestBody ApproveClaimRequest request) {
        return ClaimResponse.from(this.service.approve(claimId, request.approvedAmount()));
    }

    @PostMapping("/{claimId}/reject")
    public ClaimResponse reject(@PathVariable String claimId) {
        return ClaimResponse.from(this.service.reject(claimId));
    }

    @PostMapping("/{claimId}/pay")
    public ClaimResponse pay(@PathVariable String claimId) {
        return ClaimResponse.from(this.service.pay(claimId));
    }
}

package com.nexus.datalake.policy.domain;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PolicyRepository extends JpaRepository<Policy, Long> {

    /** A policy that has not been soft-deleted (ADR-011). */
    Optional<Policy> findByPolicyIdAndDeletedAtIsNull(Long policyId);

    /**
     * Same, but locks the row ({@code SELECT … FOR UPDATE}) for a status transition, so two
     * concurrent transitions on one policy cannot both pass the state-machine check. The
     * contract has no version column, so optimistic locking is not available.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Policy p where p.policyId = :policyId and p.deletedAt is null")
    Optional<Policy> findActiveForUpdate(@Param("policyId") Long policyId);
}

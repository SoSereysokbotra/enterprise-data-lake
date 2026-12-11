package com.nexus.datalake.common.security;

import java.util.Locale;
import java.util.Optional;

/**
 * API-key roles defined in the specification (§13).
 *
 * <ul>
 * <li>{@code simulator}: write access to the business endpoints</li>
 * <li>{@code extractor}: read-only access to the Claims extraction API</li>
 * <li>{@code admin}: admin and chaos endpoints, only under the {@code chaos} profile</li>
 * </ul>
 */
public enum ApiKeyRole {

    SIMULATOR("simulator"),

    EXTRACTOR("extractor"),

    ADMIN("admin");

    private final String value;

    ApiKeyRole(String value) {
        this.value = value;
    }

    public String value() {
        return this.value;
    }

    /**
     * Spring Security authority used for this role.
     */
    public String authority() {
        return "ROLE_" + name();
    }

    public static Optional<ApiKeyRole> fromValue(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (ApiKeyRole role : values()) {
            if (role.value.equals(normalized)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }
}

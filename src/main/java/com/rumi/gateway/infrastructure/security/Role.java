package com.rumi.gateway.infrastructure.security;

/**
 * Roles carried in the {@code role} claim of the tokens issued by rumi-iam-service. ADMINISTRATOR and RESIDENT are
 * users of a building; PLATFORM_ADMIN and PLATFORM_SUPPORT are the staff of Rumi (T10), who reach /api/v1/platform/**
 * only.
 */
public enum Role {
    ADMINISTRATOR,
    RESIDENT,
    PLATFORM_ADMIN,
    PLATFORM_SUPPORT
}

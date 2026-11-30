package com.rumi.gateway.infrastructure.security;

/**
 * Custom claims of the tokens issued by rumi-iam-service. {@code sub} holds the user id.
 */
public final class JwtClaimNames {

    public static final String ROLE = "role";
    public static final String BUILDING_IDS = "buildingIds";
    /** Token version of the user (T10a): it must be the current one, read from Redis, or the token is revoked. */
    public static final String TOKEN_VERSION = "tv";

    private JwtClaimNames() {
    }
}

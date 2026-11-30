package com.rumi.gateway.infrastructure.tokenversion;

import reactor.core.publisher.Mono;

/**
 * The current token version of each user (T10a), written by rumi-iam-service whenever it changes. A user with no
 * version written has version 0. An error (Redis down) must reach the caller, which then refuses the request: the
 * gateway fails closed rather than letting revoked tokens through.
 */
public interface TokenVersions {

    /**
     * The current version of {@code userId}. {@code presentedVersion} is the {@code tv} of the token being checked: a
     * cache may answer only if it already knows a version at least as high, since versions only go up (a token newer
     * than the cached version means the version changed and must be read again).
     */
    Mono<Integer> currentVersion(String userId, int presentedVersion);
}

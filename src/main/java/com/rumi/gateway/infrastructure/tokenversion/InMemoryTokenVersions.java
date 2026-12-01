package com.rumi.gateway.infrastructure.tokenversion;

import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token versions held in memory (rumi.token-version.store=memory), for the tests: they set a version to simulate a
 * revocation, or make the store fail to simulate Redis down.
 */
public class InMemoryTokenVersions implements TokenVersions {

    private final Map<String, Integer> versions = new ConcurrentHashMap<>();
    private volatile boolean unavailable;

    @Override
    public Mono<Integer> currentVersion(String userId, int presentedVersion) {
        if (unavailable) {
            return Mono.error(new IllegalStateException("The token version store is not available"));
        }
        return Mono.just(versions.getOrDefault(userId, 0));
    }

    public void set(String userId, int version) {
        versions.put(userId, version);
    }

    public void unavailable(boolean value) {
        this.unavailable = value;
    }

    public void clear() {
        versions.clear();
        unavailable = false;
    }
}

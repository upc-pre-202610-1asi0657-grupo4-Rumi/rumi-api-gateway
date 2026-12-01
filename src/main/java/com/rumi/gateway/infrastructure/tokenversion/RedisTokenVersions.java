package com.rumi.gateway.infrastructure.tokenversion;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads {@code rumi:tv:<userId>} from the Redis of the internal network, where rumi-iam-service writes it. Each value
 * is kept in memory for {@code cacheTtl} (10 s), so a revocation reaches the gateway within that time and Redis is not
 * read on every request. A token newer than the cached version (signed in again after a revocation) reads Redis at
 * once instead of waiting for the cache to expire. A missing key is version 0; a Redis error is returned as is, for the caller to refuse the
 * request.
 */
public class RedisTokenVersions implements TokenVersions {

    static final String KEY_PREFIX = "rumi:tv:";

    private final ReactiveStringRedisTemplate redis;
    private final Duration cacheTtl;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public RedisTokenVersions(ReactiveStringRedisTemplate redis, Duration cacheTtl, Clock clock) {
        this.redis = redis;
        this.cacheTtl = cacheTtl;
        this.clock = clock;
    }

    @Override
    public Mono<Integer> currentVersion(String userId, int presentedVersion) {
        Instant now = clock.instant();
        Cached cached = cache.get(userId);
        if (cached != null && now.isBefore(cached.expiresAt()) && cached.version() >= presentedVersion) {
            return Mono.just(cached.version());
        }
        return redis.opsForValue().get(KEY_PREFIX + userId)
                .map(Integer::parseInt)
                .defaultIfEmpty(0)
                .doOnNext(version -> cache.put(userId, new Cached(version, now.plus(cacheTtl))));
    }

    private record Cached(int version, Instant expiresAt) {
    }
}

package com.rumi.gateway.infrastructure.tokenversion;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisTokenVersionsTest {

    private static final String USER = "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f";

    @SuppressWarnings("unchecked")
    private final ReactiveValueOperations<String, String> values = mock(ReactiveValueOperations.class);
    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    private final MovableClock clock = new MovableClock();

    @Test
    void aUserWithoutAVersionHasVersionZero() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("rumi:tv:" + USER)).thenReturn(Mono.empty());

        assertThat(versions().currentVersion(USER, 0).block()).isZero();
    }

    @Test
    void aVersionIsReusedForTenSecondsThenReadAgain() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("rumi:tv:" + USER)).thenReturn(Mono.just("2"), Mono.just("3"));
        RedisTokenVersions versions = versions();

        assertThat(versions.currentVersion(USER, 2).block()).isEqualTo(2);
        clock.advance(Duration.ofSeconds(9));
        assertThat(versions.currentVersion(USER, 2).block()).isEqualTo(2);
        clock.advance(Duration.ofSeconds(1));
        assertThat(versions.currentVersion(USER, 2).block()).isEqualTo(3);
        verify(values, times(2)).get("rumi:tv:" + USER);
    }

    @Test
    void aTokenNewerThanTheCachedVersionReadsRedisAtOnce() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("rumi:tv:" + USER)).thenReturn(Mono.just("0"), Mono.just("1"));
        RedisTokenVersions versions = versions();

        assertThat(versions.currentVersion(USER, 0).block()).isZero();
        clock.advance(Duration.ofSeconds(1));
        // signed in again after a revocation: the new token must not wait for the old cached version to expire
        assertThat(versions.currentVersion(USER, 1).block()).isEqualTo(1);
        verify(values, times(2)).get("rumi:tv:" + USER);
    }

    @Test
    void anErrorOfRedisReachesTheCaller() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("rumi:tv:" + USER)).thenReturn(Mono.error(new IllegalStateException("connection refused")));

        Mono<Integer> version = versions().currentVersion(USER, 0);
        assertThatThrownBy(version::block).isInstanceOf(IllegalStateException.class);
    }

    private RedisTokenVersions versions() {
        return new RedisTokenVersions(redis, Duration.ofSeconds(10), clock);
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-11-29T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}

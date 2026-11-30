package com.rumi.gateway.infrastructure.tokenversion;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

/**
 * Wires the TokenVersions of rumi.token-version.store: redis (the default) or memory (tests). An unknown value does
 * not start.
 */
@Configuration
public class TokenVersionConfiguration {

    @Bean
    public TokenVersions tokenVersions(@Value("${rumi.token-version.store:redis}") String store,
                                       @Value("${rumi.token-version.cache-ttl:PT10S}") Duration cacheTtl,
                                       ObjectProvider<ReactiveStringRedisTemplate> redis) {
        return switch (store.trim().toLowerCase(Locale.ROOT)) {
            case "redis" -> new RedisTokenVersions(redis.getObject(), cacheTtl, Clock.systemUTC());
            case "memory" -> new InMemoryTokenVersions();
            default -> throw new IllegalStateException(
                    "Unknown rumi.token-version.store '" + store + "'; expected redis or memory");
        };
    }
}

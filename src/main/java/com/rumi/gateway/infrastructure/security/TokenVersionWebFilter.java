package com.rumi.gateway.infrastructure.security;

import com.rumi.gateway.infrastructure.tokenversion.TokenVersions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Rejects a valid token whose {@code tv} claim is not the current token version of the user (T10a): its sessions were
 * revoked, or the user was suspended or expired, so the token stops working before its 15 minutes end. Runs right after
 * the authentication, only for requests with a token. If the versions cannot be read (Redis down) the request is
 * refused with 503: the gateway fails closed. Tokens issued before the claim existed count as version 0.
 */
class TokenVersionWebFilter implements WebFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(TokenVersionWebFilter.class);

    private final TokenVersions tokenVersions;
    private final ProblemDetailResponseWriter problems;

    TokenVersionWebFilter(TokenVersions tokenVersions, ProblemDetailResponseWriter problems) {
        this.tokenVersions = tokenVersions;
        this.problems = problems;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(authentication -> Optional.of(((JwtAuthenticationToken) authentication).getToken()))
                // Mono<Void> always completes empty, so the "no token" branch cannot be a switchIfEmpty after it.
                .defaultIfEmpty(Optional.empty())
                .flatMap(jwt -> jwt.isPresent() ? check(exchange, chain, jwt.get()) : chain.filter(exchange));
    }

    private Mono<Void> check(ServerWebExchange exchange, WebFilterChain chain, Jwt jwt) {
        int presented = jwt.getClaim(JwtClaimNames.TOKEN_VERSION) instanceof Number number ? number.intValue() : 0;
        // Only the lookup may fail closed: errors of the route itself are not turned into 503.
        Mono<Optional<Integer>> current = tokenVersions.currentVersion(jwt.getSubject(), presented)
                .map(Optional::of)
                .onErrorResume(failure -> {
                    LOGGER.error("Token versions unavailable; request refused: {}", failure.toString());
                    return Mono.just(Optional.empty());
                });
        return current.flatMap(version -> {
            if (version.isEmpty()) {
                return problems.write(exchange, HttpStatus.SERVICE_UNAVAILABLE,
                        "The session cannot be checked right now. Try again in a moment.");
            }
            return version.get() == presented
                    ? chain.filter(exchange)
                    : problems.write(exchange, HttpStatus.UNAUTHORIZED, "The session was closed. Sign in again.");
        });
    }

}

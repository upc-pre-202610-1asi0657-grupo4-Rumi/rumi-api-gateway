package com.rumi.gateway.infrastructure.security;

import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import com.rumi.gateway.infrastructure.tokenversion.TokenVersions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

/**
 * Access rules of the gateway. Matchers are evaluated in order and the first match wins.
 * The finer rule "only my own building" belongs to each service, not to the gateway.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfiguration {

    static final String[] PUBLIC_PATHS = {
            "/api/v1/authentication/**",
            "/api/v1/gateway/health",
            "/v3/api-docs/**",
            "/swagger-ui.html",
            "/swagger-ui/**"
    };

    /**
     * Webhook of Mercado Pago (US24): Mercado Pago calls it without a token. It is public only for POST, and
     * rumi-billing-service refuses every notification without a valid x-signature (HMAC-SHA256 with the secret of the
     * Webhooks section). Must stay before the administrator paths: /api/v1/payments/** would capture it otherwise.
     */
    static final String MERCADOPAGO_WEBHOOK_PATH = "/api/v1/payments/webhooks/mercadopago";

    /**
     * Latest earthquakes reported by the IGP, read from Seismic's database, for both dashboards. Must stay
     * before the administrator paths: /api/v1/seismic-events/** would capture them otherwise.
     */
    static final String[] RECENT_SEISMIC_EVENT_PATHS = {
            "/api/v1/seismic-events/recent",
            "/api/v1/seismic-events/latest",
            // The history by period (?from&to): residents see the same earthquakes as the administrators.
            "/api/v1/seismic-events"
    };

    /** The checklists of the residents are for the administrator of the building (residents submit theirs by POST). */
    static final String CHECKLIST_RESPONSES_PATH = "/api/v1/checklists/responses";
    /** Editing the evacuation plan is for the administrator of the building; everyone in it reads the plan. */
    static final String EVACUATION_PLAN_EDIT_PATHS = "/api/v1/evacuation-plans/*";

    static final String[] ADMINISTRATOR_PATHS = {
            // Must stay before the building paths: /api/v1/buildings/** would capture it otherwise.
            "/api/v1/buildings/*/risk-indexes/**",
            "/api/v1/readings/**",
            "/api/v1/digital-twin/**",
            "/api/v1/seismic-events/**",
            "/api/v1/risk-indexes/**",
            "/api/v1/reports/**",
            "/api/v1/subscriptions/**",
            "/api/v1/payments/**",
            "/api/v1/thresholds/**"
    };

    /** Resident data is restricted to administrators, even though the rest of the building API is shared. */
    static final String ADMINISTRATOR_ONLY_BUILDING_RESIDENTS_PATH = "/api/v1/buildings/*/residents";

    static final String[] BUILDING_PATHS = {
            "/api/v1/buildings/**",
            "/api/v1/sensors/**",
            "/api/v1/invitations/**"
    };

    /**
     * Maintenance tasks of the administrator (T11, defence in depth: rumi-maintenance-service checks it too). Residents
     * only report damage (POST /api/v1/damage-reports). The health check of the service stays open to any token.
     */
    static final String MAINTENANCE_HEALTH_PATH = "/api/v1/inspections/health";
    static final String INSPECTION_PATHS = "/api/v1/inspections/**";
    static final String DAMAGE_BOARD_PATH = "/api/v1/damage-reports/board";
    static final String DAMAGE_REVIEW_PATH = "/api/v1/damage-reports/*/review";

    /** The platform of the staff of Rumi (T10): PLATFORM_ADMIN and PLATFORM_SUPPORT only. */
    static final String PLATFORM_PATHS = "/api/v1/platform/**";

    /**
     * Critical platform operations, for a PLATFORM_ADMIN only (PLATFORM_SUPPORT gets 403). The services check it again.
     * They must stay before {@link #PLATFORM_PATHS}.
     */
    static final String[] PLATFORM_ADMIN_ANY_METHOD_PATHS = {
            "/api/v1/platform/users/*/suspension",
            "/api/v1/platform/support-accounts/**",
            "/api/v1/platform/buildings/*/suspension",
            "/api/v1/platform/buildings/*/administrator",
            "/api/v1/platform/communications/sms/**",
            "/api/v1/platform/communications/email/**"
    };
    static final String PLATFORM_CREATE_USER_PATH = "/api/v1/platform/users";
    static final String[] PLATFORM_ADMIN_POST_PATHS = {
            "/api/v1/platform/users/*/session-revocation",
            "/api/v1/platform/users/*/anonymization"
    };
    static final String[] PLATFORM_ADMIN_PATCH_PATHS = {
            "/api/v1/platform/users/*/role",
            "/api/v1/platform/subscriptions/*"
    };

    /** A resident accepts an invitation here; it must stay before the POST rule of the building paths. */
    static final String ACCEPT_INVITATION_PATH = "/api/v1/invitations/accept";

    private static final String ADMINISTRATOR = Role.ADMINISTRATOR.name();
    private static final String RESIDENT = Role.RESIDENT.name();
    private static final String PLATFORM_ADMIN = Role.PLATFORM_ADMIN.name();
    private static final String PLATFORM_SUPPORT = Role.PLATFORM_SUPPORT.name();

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
            ProblemDetailAccessDeniedHandler accessDeniedHandler,
            TokenVersions tokenVersions,
            ProblemDetailResponseWriter problems
    ) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(PUBLIC_PATHS).permitAll()
                        .pathMatchers(HttpMethod.POST, MERCADOPAGO_WEBHOOK_PATH).permitAll()
                        .pathMatchers(PLATFORM_ADMIN_ANY_METHOD_PATHS).hasRole(PLATFORM_ADMIN)
                        .pathMatchers(HttpMethod.POST, PLATFORM_CREATE_USER_PATH).hasRole(PLATFORM_ADMIN)
                        .pathMatchers(HttpMethod.POST, PLATFORM_ADMIN_POST_PATHS).hasRole(PLATFORM_ADMIN)
                        .pathMatchers(HttpMethod.PATCH, PLATFORM_ADMIN_PATCH_PATHS).hasRole(PLATFORM_ADMIN)
                        .pathMatchers(PLATFORM_PATHS).hasAnyRole(PLATFORM_ADMIN, PLATFORM_SUPPORT)
                        .pathMatchers(HttpMethod.GET, RECENT_SEISMIC_EVENT_PATHS).hasAnyRole(ADMINISTRATOR, RESIDENT)
                        .pathMatchers(HttpMethod.GET, ADMINISTRATOR_ONLY_BUILDING_RESIDENTS_PATH)
                        .hasRole(ADMINISTRATOR)
                        .pathMatchers(ADMINISTRATOR_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.GET, CHECKLIST_RESPONSES_PATH).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.PUT, EVACUATION_PLAN_EDIT_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.POST, ACCEPT_INVITATION_PATH).hasRole(RESIDENT)
                        .pathMatchers(MAINTENANCE_HEALTH_PATH).authenticated()
                        .pathMatchers(INSPECTION_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.GET, DAMAGE_BOARD_PATH).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.PATCH, DAMAGE_REVIEW_PATH).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.GET, BUILDING_PATHS).hasAnyRole(ADMINISTRATOR, RESIDENT)
                        .pathMatchers(HttpMethod.POST, BUILDING_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.PUT, BUILDING_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.PATCH, BUILDING_PATHS).hasRole(ADMINISTRATOR)
                        .pathMatchers(HttpMethod.DELETE, BUILDING_PATHS).hasRole(ADMINISTRATOR)
                        // users, device-tokens, evacuation-plans, checklists, damage reports (POST), alerts and
                        // any other path: a valid token of any role. The services refuse the platform roles on the
                        // data of a building (T11).
                        .anyExchange().authenticated())
                // Revoked tokens (T10a): right after the authentication, before the rules above.
                .addFilterAfter(new TokenVersionWebFilter(tokenVersions, problems),
                        SecurityWebFiltersOrder.AUTHENTICATION)
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleAuthenticationConverter()))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .build();
    }

    /**
     * Maps the {@code role} claim to the authority {@code ROLE_<role>}.
     */
    private static ReactiveJwtAuthenticationConverterAdapter roleAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(JwtClaimNames.ROLE);
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}

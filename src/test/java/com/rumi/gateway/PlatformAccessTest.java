package com.rumi.gateway;

import com.rumi.gateway.infrastructure.tokenversion.InMemoryTokenVersions;
import com.rumi.gateway.infrastructure.tokenversion.TokenVersions;
import com.rumi.gateway.support.JwtTestTokens;
import com.rumi.gateway.support.StubServiceBackend;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

/**
 * T10a at the gateway: /api/v1/platform/** only for the staff of Rumi, the critical operations only for a
 * PLATFORM_ADMIN, and a token whose version is not the current one of the user stops working (401), with 503 when the
 * versions cannot be read (fail closed).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PlatformAccessTest {

    @DynamicPropertySource
    static void routeToStubBackend(DynamicPropertyRegistry registry) {
        StubServiceBackend.registerServiceUrls(registry);
    }

    @Autowired
    private WebTestClient client;

    @Autowired
    private TokenVersions tokenVersions;

    @Value("${rumi.security.jwt.secret}")
    private String secret;

    private JwtTestTokens tokens;

    @BeforeEach
    void createTokens() {
        tokens = new JwtTestTokens(secret);
    }

    @AfterEach
    void resetTheVersions() {
        ((InMemoryTokenVersions) tokenVersions).clear();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/platform/users",
            "GET, /api/v1/platform/users/1",
            "PATCH, /api/v1/platform/users/1",
            "POST, /api/v1/platform/users/1/password-reset",
            "GET, /api/v1/platform/audit/users/1",
            "GET, /api/v1/platform/buildings",
            "GET, /api/v1/platform/subscriptions"
    })
    void bothPlatformRolesReachTheSharedPlatformPaths(HttpMethod method, String path) {
        expect(method, path, platform("PLATFORM_SUPPORT"), 200);
        expect(method, path, platform("PLATFORM_ADMIN"), 200);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/platform/users",
            "PATCH, /api/v1/platform/users/1/role",
            "POST, /api/v1/platform/users/1/suspension",
            "DELETE, /api/v1/platform/users/1/suspension",
            "POST, /api/v1/platform/users/1/session-revocation",
            "POST, /api/v1/platform/users/1/anonymization",
            "POST, /api/v1/platform/support-accounts",
            "PATCH, /api/v1/platform/subscriptions/1",
            "POST, /api/v1/platform/buildings/1/suspension",
            "PUT, /api/v1/platform/buildings/1/administrator",
            "POST, /api/v1/platform/communications/sms/preview",
            "POST, /api/v1/platform/communications/sms",
            "POST, /api/v1/platform/communications/email"
    })
    void theCriticalOperationsAreForAPlatformAdminOnly(HttpMethod method, String path) {
        expect(method, path, platform("PLATFORM_SUPPORT"), 403);
        expect(method, path, platform("PLATFORM_ADMIN"), 200);
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/platform/users",
            "POST, /api/v1/platform/users/1/session-revocation",
            "GET, /api/v1/platform/buildings",
            "GET, /api/v1/platform/subscriptions",
            "POST, /api/v1/platform/communications/sms",
            "POST, /api/v1/platform/communications/email"
    })
    void aBuildingRoleNeverReachesThePlatform(HttpMethod method, String path) {
        expect(method, path, tokens.administrator(), 403);
        expect(method, path, tokens.resident(), 403);
        client.method(method).uri(path).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void aTokenOfAnOlderVersionStopsWorking() {
        String issuedBeforeTheRevocation = tokens.sign(secret, claims -> claims.claim("role", "RESIDENT")
                .claim("buildingIds", List.of(JwtTestTokens.BUILDING_ID)).claim("tv", 0));
        expect(HttpMethod.GET, "/api/v1/alerts", issuedBeforeTheRevocation, 200);

        ((InMemoryTokenVersions) tokenVersions).set(JwtTestTokens.USER_ID, 1);

        client.get().uri("/api/v1/alerts").headers(headers -> headers.setBearerAuth(issuedBeforeTheRevocation))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.detail").isEqualTo("The session was closed. Sign in again.");
        String issuedAfter = tokens.sign(secret, claims -> claims.claim("role", "RESIDENT")
                .claim("buildingIds", List.of(JwtTestTokens.BUILDING_ID)).claim("tv", 1));
        expect(HttpMethod.GET, "/api/v1/alerts", issuedAfter, 200);
    }

    @Test
    void withoutTheVersionsTheGatewayFailsClosedButPublicRoutesStillWork() {
        ((InMemoryTokenVersions) tokenVersions).unavailable(true);

        expect(HttpMethod.GET, "/api/v1/alerts", tokens.resident(), 503);
        client.post().uri("/api/v1/authentication/sign-in").exchange().expectStatus().isOk();
    }

    private String platform(String role) {
        return tokens.token(role, List.of());
    }

    private void expect(HttpMethod method, String path, String token, int status) {
        client.method(method).uri(path).headers(headers -> headers.setBearerAuth(token))
                .exchange().expectStatus().isEqualTo(status);
    }
}

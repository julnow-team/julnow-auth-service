package com.julnow.auth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.julnow.auth.config.JwtConfig;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.model.user.Role;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-with-more-than-32-bytes";

    private JwtService jwtService;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(new JwtConfig().jwtEncoder(SECRET), 60);
        decoder = NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void tokenHasTheAgreedClaims() {
        Jwt jwt = decoder.decode(jwtService.issueAccessToken(7L, Role.OWNER));

        assertEquals("julnow-auth", jwt.getClaimAsString("iss"));
        assertEquals("7", jwt.getSubject());
        assertEquals("OWNER", jwt.getClaimAsString("role"));
        assertNull(jwt.getClaim("perms"));
        assertEquals(Duration.ofMinutes(60), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    @Test
    void adminTokenHasRoleAndPermissions() {
        Jwt jwt = decoder.decode(jwtService.issueAdminAccessToken(3L, "FINANCE",
                Set.of(Permission.PAYMENTS_VIEW, Permission.OVERVIEW_VIEW)));

        assertEquals("ADMIN", jwt.getClaimAsString("role"));
        assertEquals("FINANCE", jwt.getClaimAsString("adminRole"));
        assertEquals(List.of("OVERVIEW_VIEW", "PAYMENTS_VIEW"), jwt.getClaimAsStringList("perms"));
    }

    @Test
    void shortSecretIsRejected() {
        assertThrows(IllegalStateException.class, () -> new JwtConfig().jwtEncoder("too-short"));
    }
}

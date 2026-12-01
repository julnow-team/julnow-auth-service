package com.julnow.auth.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.julnow.auth.model.user.Permission;
import com.julnow.auth.model.user.Role;

@Service
public class JwtService {

    private static final String ISSUER = "julnow-auth";

    private final JwtEncoder jwtEncoder;
    private final Duration accessExpiry;

    public JwtService(JwtEncoder jwtEncoder,
                      @Value("${julnow.jwt.access-expiry-minutes}") long accessExpiryMinutes) {
        this.jwtEncoder = jwtEncoder;
        this.accessExpiry = Duration.ofMinutes(accessExpiryMinutes);
    }

    // The gateway reads sub as the user id and role to check ADMIN
    public String issueAccessToken(Long userId, Role role) {
        return encode(baseClaims(userId, role, Instant.now()).build());
    }

    // Admins also get their admin role and permissions. A role change works from the next login
    public String issueAdminAccessToken(Long userId, String adminRole, Collection<Permission> permissions) {
        JwtClaimsSet claims = baseClaims(userId, Role.ADMIN, Instant.now())
                .claim("adminRole", adminRole)
                .claim("perms", permissions.stream().sorted().map(Permission::name).toList())
                .build();
        return encode(claims);
    }

    private JwtClaimsSet.Builder baseClaims(Long userId, Role role, Instant now) {
        return JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .claim("role", role.name())
                .issuedAt(now)
                .expiresAt(now.plus(accessExpiry));
    }

    private String encode(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

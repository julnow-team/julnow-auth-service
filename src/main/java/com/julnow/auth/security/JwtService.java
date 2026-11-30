package com.julnow.auth.security;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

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
    public String issueAccessToken(Long userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .claim("role", role)
                .issuedAt(now)
                .expiresAt(now.plus(accessExpiry))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

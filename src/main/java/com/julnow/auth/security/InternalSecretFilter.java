package com.julnow.auth.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Lets another JulNow service call /internal/** with the shared secret.
// No secret or a wrong one stays anonymous, so the security rule answers 403
public class InternalSecretFilter extends OncePerRequestFilter {

    public static final String INTERNAL_SECRET = "X-Internal-Secret";

    public static final int MIN_SECRET_BYTES = 32;

    private final byte[] secret;

    public InternalSecretFilter(String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        if (this.secret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("INTERNAL_API_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String sent = request.getHeader(INTERNAL_SECRET);
        // isEqual takes the same time for any wrong secret, so it can't be guessed letter by letter
        if (sent != null && MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8), secret)) {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("internal", null, List.of()));
            SecurityContextHolder.setContext(context);
        }

        chain.doFilter(request, response);
    }
}

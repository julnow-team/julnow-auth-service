package com.julnow.auth.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// The gateway checks the JWT and sends the user in X-User-* headers. This turns them into
// the Spring Security login. Other services copy this filter.
// Rule: X-User-Id AND X-User-Role are both needed, otherwise the request stays anonymous.
public class GatewayHeadersFilter extends OncePerRequestFilter {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";
    public static final String PERMISSIONS = "X-User-Permissions";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Long userId = parseId(request.getHeader(USER_ID));
        String role = request.getHeader(USER_ROLE);

        if (userId != null && role != null && !role.isBlank()) {
            List<GrantedAuthority> authorities = new ArrayList<>();
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.trim()));
            String perms = request.getHeader(PERMISSIONS);
            if (perms != null) {
                for (String perm : perms.split(",")) {
                    if (!perm.isBlank()) {
                        authorities.add(new SimpleGrantedAuthority(perm.trim()));
                    }
                }
            }
            // The principal is the user id, controllers read it with @AuthenticationPrincipal Long
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId, null, authorities));
            SecurityContextHolder.setContext(context);
        }

        chain.doFilter(request, response);
    }

    private Long parseId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

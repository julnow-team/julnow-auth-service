package com.julnow.auth.config;

import com.julnow.auth.common.RestAccessDeniedHandler;
import com.julnow.auth.common.RestAuthenticationEntryPoint;
import com.julnow.auth.security.GatewayHeadersFilter;
import com.julnow.auth.security.InternalSecretFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration
// Endpoints can also check a permission with @PreAuthorize("hasAuthority('USERS_VIEW')")
@EnableMethodSecurity
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(RestAuthenticationEntryPoint authenticationEntryPoint,
                          RestAccessDeniedHandler accessDeniedHandler) {
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    // Calls from other services. Only the secret counts here, the X-User-* headers are not read
    @Bean
    @Order(1)
    public SecurityFilterChain internalFilterChain(HttpSecurity http,
                                                   @Value("${julnow.internal.secret}") String secret) throws Exception {
        http
                .securityMatcher("/internal/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // There is no login here, so a wrong secret is always 403
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, e) -> accessDeniedHandler.handle(request, response,
                                new AccessDeniedException("Wrong internal secret")))
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(new InternalSecretFilter(secret), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated());

        return http.build();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                // No session, every request carries its own token
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // The gateway already checked the token, the user comes in the X-User-* headers
                .addFilterBefore(new GatewayHeadersFilter(), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                // Spring forwards errors to /error, it must stay open
                                "/error",
                                "/actuator/health",
                                // Mobile sign up and login. Exact paths only, other /api/auth paths need login
                                "/api/auth/register",
                                "/api/auth/otp/verify",
                                "/api/auth/otp/resend",
                                "/api/auth/login",
                                // Admin login steps, before the admin has a token
                                "/api/admin/auth/login",
                                "/api/admin/auth/mfa",
                                "/api/admin/auth/mfa/resend",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**"
                        ).permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated());

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

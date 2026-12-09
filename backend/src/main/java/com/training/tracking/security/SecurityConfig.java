package com.training.tracking.security;

import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.AuthRateLimitFilter.Limit;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // The limits' names, which are also the values of auth.rate_limited's "limit" label.
    private static final String LOGIN_LIMIT = "login";
    private static final String PASSWORD_RESET_LIMIT = "password-reset";
    private static final String INVITATION_LIMIT = "invitation";
    private static final String ACCOUNT_RESTORE_LIMIT = "account-restore";

    @Value("${app.cors.allowed-origins}")
    private String[] allowedOrigins;

    @Value("${app.rate-limit.client-ip-header:}")
    private String clientIpHeader;

    @Value("${app.rate-limit.login.max-attempts}")
    private int loginMaxAttempts;

    @Value("${app.rate-limit.login.window}")
    private Duration loginWindow;

    @Value("${app.rate-limit.password-reset.max-attempts}")
    private int passwordResetMaxAttempts;

    @Value("${app.rate-limit.password-reset.window}")
    private Duration passwordResetWindow;

    @Value("${app.rate-limit.invitation.max-attempts}")
    private int invitationMaxAttempts;

    @Value("${app.rate-limit.invitation.window}")
    private Duration invitationWindow;

    @Value("${app.rate-limit.account-restore.max-attempts}")
    private int accountRestoreMaxAttempts;

    @Value("${app.rate-limit.account-restore.window}")
    private Duration accountRestoreWindow;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(allowedOrigins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // The refresh cookie, for a frontend on another origin such as the dev server. Safe only
        // because the origins are an explicit list, never "*".
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtService jwtService,
                                                   AuthRateLimiter rateLimiter,
                                                   AdminAccess adminAccess,
                                                   UserRepository userRepository,
                                                   MeterRegistry meterRegistry) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**", "/error").permitAll()
                        // The token in the path authenticates the feed; see CalendarFeedController.
                        .requestMatchers(HttpMethod.GET, "/api/calendar/*").permitAll()
                        // For the container healthcheck. Matches on the management port only, which
                        // nothing outside the compose network reaches.
                        .requestMatchers(EndpointRequest.to("health")).permitAll()
                        .requestMatchers("/api/admin/**").access(adminAccess)
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling.authenticationEntryPoint(this::unauthorized))
                .addFilterBefore(authRateLimitFilter(rateLimiter, meterRegistry), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, userRepository), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Both reset steps share one limit, so asking for fresh codes doesn't buy more guesses; the two
     * invitation steps likewise, and the two account-restore steps.
     */
    private AuthRateLimitFilter authRateLimitFilter(AuthRateLimiter rateLimiter, MeterRegistry meterRegistry) {
        Limit passwordReset = new Limit(PASSWORD_RESET_LIMIT, passwordResetMaxAttempts, passwordResetWindow);
        Limit invitation = new Limit(INVITATION_LIMIT, invitationMaxAttempts, invitationWindow);
        Limit accountRestore = new Limit(ACCOUNT_RESTORE_LIMIT, accountRestoreMaxAttempts, accountRestoreWindow);
        Map<String, Limit> limitsByPath = Map.of(
                "/api/auth/login", new Limit(LOGIN_LIMIT, loginMaxAttempts, loginWindow),
                "/api/auth/password-reset/request", passwordReset,
                "/api/auth/password-reset/confirm", passwordReset,
                "/api/auth/invitation/lookup", invitation,
                "/api/auth/invitation/accept", invitation,
                "/api/auth/account-restore/lookup", accountRestore,
                "/api/auth/account-restore/confirm", accountRestore);
        return new AuthRateLimitFilter(rateLimiter, limitsByPath, clientIpHeader, meterRegistry);
    }

    private void unauthorized(HttpServletRequest request,
                               HttpServletResponse response,
                               AuthenticationException ex) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"unauthorized\"}");
    }
}

package com.smartbuy.config;

import com.smartbuy.security.JwtAccessDeniedHandler;
import com.smartbuy.security.JwtAuthenticationEntryPoint;
import com.smartbuy.security.JwtAuthenticationFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
    private final Environment environment;

    @Value("${app.cors.allowed-origins:http://localhost:3000,http://localhost:5500,http://127.0.0.1:5500,http://localhost:8080}")
    private String allowedOrigins;

    @Value("${app.monitoring.prometheus-scrape-token:}")
    private String prometheusScrapeToken;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint,
            JwtAccessDeniedHandler jwtAccessDeniedHandler,
            Environment environment) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.jwtAuthenticationEntryPoint = jwtAuthenticationEntryPoint;
        this.jwtAccessDeniedHandler = jwtAccessDeniedHandler;
        this.environment = environment;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        boolean isProd = environment.acceptsProfiles(Profiles.of("prod"));
        boolean isDev = environment.acceptsProfiles(Profiles.of("dev"));

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(policy -> policy.policy("geolocation=(), microphone=(), camera=()"))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                isProd
                                        ? "default-src 'self'; frame-ancestors 'none'; object-src 'none'"
                                        : "default-src 'self' 'unsafe-inline' data:; frame-ancestors 'none'; object-src 'none'"
                        ))
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                        .accessDeniedHandler(jwtAccessDeniedHandler)
                )
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();

                    // Health probes (public) vs Prometheus scrape (ADMIN or dedicated internal token) vs other actuator (ADMIN only)
                    auth.requestMatchers(
                            "/actuator/health",
                            "/actuator/health/liveness",
                            "/actuator/health/readiness",
                            "/api/v1/health"
                    ).permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/actuator/prometheus").hasAnyRole("ADMIN", "METRICS_SCRAPER");
                    auth.requestMatchers("/actuator/**").hasRole("ADMIN");

                    // Swagger / OpenAPI documentation (explicitly disabled in prod profile)
                    if (!isProd) {
                        auth.requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll();
                    } else {
                        auth.requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).denyAll();
                    }

                    // Public authentication endpoints (admin provisioning & dev activation removed from public access)
                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/register",
                            "/api/auth/login",
                            "/api/auth/refresh",
                            "/api/auth/logout"
                    ).permitAll();

                    // Development activation endpoint is disabled across all profiles
                    auth.requestMatchers("/api/auth/dev/**").denyAll();

                    // Public product & catalog browsing
                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/products/**",
                            "/api/categories/**",
                            "/api/brands/**",
                            "/api/recommendations/trending",
                            "/api/recommendations/similar/**",
                            "/api/recommendations/frequently-bought-together/**"
                    ).permitAll();

                    // Payment webhook (signature-verified inside service; fails closed when disabled)
                    auth.requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll();

                    // Administrator endpoints
                    auth.requestMatchers("/api/admin/**").hasRole("ADMIN");

                    // Authenticated customer/user endpoints
                    auth.requestMatchers(
                            "/api/auth/change-password",
                            "/api/customers/me/**",
                            "/api/cart/**",
                            "/api/wishlist/**",
                            "/api/orders/**",
                            "/api/payments/**",
                            "/api/shipments/**",
                            "/api/recommendations/**",
                            "/api/interactions/**",
                            "/api/complaints/**",
                            "/api/chatbot/**"
                    ).authenticated();

                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(prometheusScrapeTokenFilter(), JwtAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Authenticates internal Prometheus scrapers exclusively for GET /actuator/prometheus
     * using a constant-time bearer token comparison. Fails closed when unconfigured.
     */
    private OncePerRequestFilter prometheusScrapeTokenFilter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    FilterChain filterChain) throws ServletException, IOException {

                if (prometheusScrapeToken != null && !prometheusScrapeToken.isBlank()
                        && HttpMethod.GET.matches(request.getMethod())
                        && "/actuator/prometheus".equals(request.getRequestURI())
                        && SecurityContextHolder.getContext().getAuthentication() == null) {
                    String authHeader = request.getHeader("Authorization");
                    if (authHeader != null && authHeader.startsWith("Bearer ")) {
                        String candidate = authHeader.substring(7);
                        if (MessageDigest.isEqual(
                                candidate.getBytes(StandardCharsets.UTF_8),
                                prometheusScrapeToken.getBytes(StandardCharsets.UTF_8))) {
                            UsernamePasswordAuthenticationToken scraperAuth =
                                    new UsernamePasswordAuthenticationToken(
                                            "prometheus-scraper",
                                            null,
                                            List.of(new SimpleGrantedAuthority("ROLE_METRICS_SCRAPER"))
                                    );
                            SecurityContextHolder.getContext().setAuthentication(scraperAuth);
                        }
                    }
                }
                filterChain.doFilter(request, response);
            }
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .toList();

        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Requested-With", "Origin", "X-Idempotency-Key", "X-Correlation-ID"));
        configuration.setExposedHeaders(List.of("Authorization", "X-Correlation-ID"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}

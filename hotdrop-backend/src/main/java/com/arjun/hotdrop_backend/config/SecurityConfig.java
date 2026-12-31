package com.arjun.hotdrop_backend.config;

import com.arjun.hotdrop_backend.filter.CsrfProtectionFilter;
import com.arjun.hotdrop_backend.filter.JwtAuthenticationFilter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configures stateless Spring Security, CORS, OAuth2 login, CSRF/JWT filter ordering, and route authorization.
 */
@Slf4j
@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendURL;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final com.arjun.hotdrop_backend.security.oauth2.CustomOAuth2UserService customOAuth2UserService;
    private final com.arjun.hotdrop_backend.security.oauth2.CustomOidcUserService customOidcUserService;
    private final com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler;
    private final com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler;
    private final com.arjun.hotdrop_backend.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository cookieAuthorizationRequestRepository;
    private final CsrfProtectionFilter csrfProtectionFilter;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            com.arjun.hotdrop_backend.security.oauth2.CustomOAuth2UserService customOAuth2UserService,
            com.arjun.hotdrop_backend.security.oauth2.CustomOidcUserService customOidcUserService,
            com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler,
            com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler,
            com.arjun.hotdrop_backend.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository cookieAuthorizationRequestRepository) {
        this(jwtAuthenticationFilter, customOAuth2UserService, customOidcUserService,
                oAuth2AuthenticationSuccessHandler, oAuth2AuthenticationFailureHandler,
                cookieAuthorizationRequestRepository, null);
    }

    @Autowired
    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            com.arjun.hotdrop_backend.security.oauth2.CustomOAuth2UserService customOAuth2UserService,
            com.arjun.hotdrop_backend.security.oauth2.CustomOidcUserService customOidcUserService,
            com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler,
            com.arjun.hotdrop_backend.security.oauth2.OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler,
            com.arjun.hotdrop_backend.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository cookieAuthorizationRequestRepository,
            @Autowired(required = false) CsrfProtectionFilter csrfProtectionFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.customOAuth2UserService = customOAuth2UserService;
        this.customOidcUserService = customOidcUserService;
        this.oAuth2AuthenticationSuccessHandler = oAuth2AuthenticationSuccessHandler;
        this.oAuth2AuthenticationFailureHandler = oAuth2AuthenticationFailureHandler;
        this.cookieAuthorizationRequestRepository = cookieAuthorizationRequestRepository;
        this.csrfProtectionFilter = csrfProtectionFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {
        http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sessionConfig ->
                        sessionConfig.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/auth/set-password", "/auth/change-password", "/auth/logout-all")
                        .authenticated()
                        .requestMatchers("/auth/**", "/oauth2/**", "/login/oauth2/**")
                        .permitAll()
                        .requestMatchers(
                                "/",
                                "/health",
                                "/public/**",
                                "/actuator/health",
                                "/actuator/prometheus/**",
                                "/actuator/metrics",
                                "/actuator/metrics/**",
                                "/ws/**",
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/users/*/get-all-following",
                                "/users/*/get-all-followers",
                                "/users/search/**",
                                "/users/suggestions/**"
                        ).permitAll()

                        .requestMatchers(HttpMethod.GET,
                                "/posts/feed",
                                "/posts/get-post-by-postId/*",
                                "/posts/get-user-post/*",
                                "/posts/share-post/*",
                                "/posts/get-comment-by-post-id/*",
                                "/posts/*/get-who-likes-post"
                        ).permitAll()
                        .requestMatchers("/admin/**")
                        .hasRole("ADMIN")
                        .anyRequest()
                        .authenticated()
                )
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(
                                (request, response, authException) -> {
                                    log.warn("Please log in to access [{}]: {}", request.getRequestURI(), authException.getMessage());
                                    writeSecurityError(response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Please log in to access this page.", request.getRequestURI());
                                }
                        )
                        .accessDeniedHandler(
                                (request, response, accessDeniedException) -> {
                                    log.warn("Access denied for [{}]: {}", request.getRequestURI(), accessDeniedException.getMessage());
                                    writeSecurityError(response, HttpStatus.FORBIDDEN, "Forbidden", "You do not have permission to access this resource.", request.getRequestURI());
                                }
                        )
                )
                .oauth2Login(oauth2 -> oauth2
                        .authorizationEndpoint(authorization -> authorization
                                .baseUri("/oauth2/authorization")
                                .authorizationRequestRepository(cookieAuthorizationRequestRepository)
                        )
                        .redirectionEndpoint(redirection -> redirection
                                .baseUri("/login/oauth2/code/*")
                        )
                        .userInfoEndpoint(userInfo -> userInfo
                                .userService(customOAuth2UserService)
                                .oidcUserService(customOidcUserService)
                        )
                        .successHandler(oAuth2AuthenticationSuccessHandler)
                        .failureHandler(oAuth2AuthenticationFailureHandler)
                )
                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                );
        if (csrfProtectionFilter != null) {
            http.addFilterBefore(csrfProtectionFilter, JwtAuthenticationFilter.class);
        }
        return http.build();
    }
    private static final ObjectMapper SECURITY_OBJECT_MAPPER = new ObjectMapper();

    private void writeSecurityError(
            jakarta.servlet.http.HttpServletResponse response,
            HttpStatus status,
            String error,
            String message,
            String path
    ) throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", error);
        body.put("message", message);
        body.put("path", path);
        response.getWriter().write(SECURITY_OBJECT_MAPPER.writeValueAsString(body));
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(frontendURL.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
                .toList();
        if (origins.isEmpty()) {
            origins = List.of("http://localhost:5173");
        }
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "HEAD", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of(CsrfProtectionFilter.CSRF_RESPONSE_HEADER_NAME));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
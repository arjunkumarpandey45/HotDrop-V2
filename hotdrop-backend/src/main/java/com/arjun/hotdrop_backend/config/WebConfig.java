package com.arjun.hotdrop_backend.config;

import org.springframework.context.annotation.Configuration;

/**
 * Web MVC configuration.
 * CORS is configured exclusively in {@link SecurityConfig#corsConfigurationSource()} so Spring Security
 * handles preflight requests and exposed headers consistently across all endpoints.
 */
@Configuration
public class WebConfig {
}

package com.arjun.hotdrop_backend.config;

import com.arjun.hotdrop_backend.controller.RootController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CorsConfigurationTest {

    @Test
    @DisplayName("CORS configuration should allow exact frontend origin with credentials enabled and no wildcard")
    void testCorsConfiguration_ExactOriginAndCredentials() {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "https://hotdrop-v2.vercel.app");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/users/me");

        CorsConfiguration config = source.getCorsConfiguration(request);
        assertThat(config).isNotNull();
        assertThat(config.getAllowCredentials()).isTrue();
        assertThat(config.getAllowedOrigins()).containsExactly("https://hotdrop-v2.vercel.app");
        assertThat(config.getAllowedOrigins()).doesNotContain("*");
        assertThat(config.checkOrigin("https://hotdrop-v2.vercel.app")).isEqualTo("https://hotdrop-v2.vercel.app");
        assertThat(config.checkOrigin("https://malicious-origin.com")).isNull();
        assertThat(config.getAllowedMethods()).contains("GET", "POST", "PUT", "DELETE", "OPTIONS", "HEAD", "PATCH");
        assertThat(config.getMaxAge()).isEqualTo(3600L);
    }

    @Test
    @DisplayName("CORS configuration should strip trailing slash from frontendURL")
    void testCorsConfiguration_StripsTrailingSlash() {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "https://hotdrop-v2.vercel.app/");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/auth/login");

        CorsConfiguration config = source.getCorsConfiguration(request);
        assertThat(config).isNotNull();
        // Modern browsers send Origin without trailing slash
        assertThat(config.checkOrigin("https://hotdrop-v2.vercel.app")).isEqualTo("https://hotdrop-v2.vercel.app");
    }

    @Test
    @DisplayName("CORS configuration should support comma-separated origins")
    void testCorsConfiguration_SupportsMultipleCommaSeparatedOrigins() {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "http://localhost:5173, https://hotdrop-v2.vercel.app, https://preview.vercel.app/");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/auth/refresh");

        CorsConfiguration config = source.getCorsConfiguration(request);
        assertThat(config).isNotNull();
        assertThat(config.checkOrigin("http://localhost:5173")).isEqualTo("http://localhost:5173");
        assertThat(config.checkOrigin("https://hotdrop-v2.vercel.app")).isEqualTo("https://hotdrop-v2.vercel.app");
        assertThat(config.checkOrigin("https://preview.vercel.app")).isEqualTo("https://preview.vercel.app");
        assertThat(config.checkOrigin("https://unauthorized.com")).isNull();
    }

    @Test
    @DisplayName("CORS configuration should fallback to localhost:5173 when frontendURL is empty")
    void testCorsConfiguration_FallbackWhenEmpty() {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest();

        CorsConfiguration config = source.getCorsConfiguration(request);
        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).containsExactly("http://localhost:5173");
    }

    @Test
    @DisplayName("CorsFilter should handle OPTIONS preflight with credentialed headers")
    void testCorsFilter_PreflightOptionsRequest() throws Exception {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "https://hotdrop-v2.vercel.app");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RootController())
                .addFilters(new CorsFilter(source))
                .build();

        mockMvc.perform(options("/health")
                        .header(HttpHeaders.ORIGIN, "https://hotdrop-v2.vercel.app")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type, Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://hotdrop-v2.vercel.app"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("POST")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"));
    }

    @Test
    @DisplayName("CorsFilter should add CORS headers on actual credentialed GET requests")
    void testCorsFilter_ActualGetRequest() throws Exception {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "https://hotdrop-v2.vercel.app");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RootController())
                .addFilters(new CorsFilter(source))
                .build();

        mockMvc.perform(get("/health")
                        .header(HttpHeaders.ORIGIN, "https://hotdrop-v2.vercel.app"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://hotdrop-v2.vercel.app"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    @DisplayName("CorsFilter should reject requests from unauthorized origins")
    void testCorsFilter_UnauthorizedOrigin() throws Exception {
        SecurityConfig securityConfig = new SecurityConfig(
                null, null, null, null, null, null
        );
        ReflectionTestUtils.setField(securityConfig, "frontendURL", "https://hotdrop-v2.vercel.app");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RootController())
                .addFilters(new CorsFilter(source))
                .build();

        mockMvc.perform(get("/health")
                        .header(HttpHeaders.ORIGIN, "https://evil-hacker.com"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}

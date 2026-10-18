package com.arjun.hotdrop_backend.filter;

import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private ErrorMapper errorMapper;
    @Mock
    private JwtService jwtService;
    @Mock
    private UserDetailsService userDetailsService;
    @Mock
    private TokenBlacklistService tokenBlacklistService;
    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private HttpServletRequest request;
    @Mock
    private HttpServletResponse response;
    @Mock
    private FilterChain filterChain;

    @InjectMocks
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("shouldNotFilter should return false for /auth/set-password and /auth/change-password")
    void shouldNotFilter_PasswordEndpoints_ReturnsFalse() {
        when(request.getRequestURI()).thenReturn("/auth/set-password");
        assertThat(jwtAuthenticationFilter.shouldNotFilter(request)).isFalse();

        when(request.getRequestURI()).thenReturn("/auth/change-password");
        assertThat(jwtAuthenticationFilter.shouldNotFilter(request)).isFalse();
    }

    @Test
    @DisplayName("shouldNotFilter should return true for unauthenticated /auth/login or /auth/signup")
    void shouldNotFilter_PublicAuthEndpoints_ReturnsTrue() {
        when(request.getRequestURI()).thenReturn("/auth/login");
        assertThat(jwtAuthenticationFilter.shouldNotFilter(request)).isTrue();

        when(request.getRequestURI()).thenReturn("/auth/signup");
        assertThat(jwtAuthenticationFilter.shouldNotFilter(request)).isTrue();

        when(request.getRequestURI()).thenReturn("/public/posts");
        assertThat(jwtAuthenticationFilter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("doFilterInternal should authenticate user when valid accessToken cookie is provided")
    void doFilterInternal_ValidCookie_AuthenticatesUser() throws Exception {
        Cookie authCookie = new Cookie("accessToken", "valid-jwt-token");
        when(request.getCookies()).thenReturn(new Cookie[]{authCookie});
        when(tokenBlacklistService.isTokenBlacklisted("valid-jwt-token")).thenReturn(false);
        when(jwtService.validateJwtToken("valid-jwt-token")).thenReturn(true);
        when(jwtService.extractHotdropId("valid-jwt-token")).thenReturn("google_user");

        UserDetails userDetails = new User("google_user", "", Collections.emptyList());
        when(userDetailsService.loadUserByUsername("google_user")).thenReturn(userDetails);

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("google_user");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("doFilterInternal should authenticate user when Authorization Bearer header is provided")
    void doFilterInternal_BearerHeader_AuthenticatesUser() throws Exception {
        when(request.getHeader("Authorization")).thenReturn("Bearer valid-bearer-token");
        when(tokenBlacklistService.isTokenBlacklisted("valid-bearer-token")).thenReturn(false);
        when(jwtService.validateJwtToken("valid-bearer-token")).thenReturn(true);
        when(jwtService.extractHotdropId("valid-bearer-token")).thenReturn("google_user");

        UserDetails userDetails = new User("google_user", "", Collections.emptyList());
        when(userDetailsService.loadUserByUsername("google_user")).thenReturn(userDetails);

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("google_user");
        verify(filterChain).doFilter(request, response);
    }
}

package com.arjun.hotdrop_backend.filter;

import com.arjun.hotdrop_backend.error.ApiErrorResponseDto;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.common.lang.NonNull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * Authenticates incoming requests using JWT access tokens from the Authorization header or cookies
 * and rejects tokens present in the blacklist.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final ErrorMapper errorMapper;
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final TokenBlacklistService tokenBlacklistService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String jwt = extractJwtFromCookie(request);

        if (jwt == null) {
            filterChain.doFilter(request, response);
            return;
        }

        if (tokenBlacklistService.isTokenBlacklisted(jwt)) {
            log.warn("Request with blacklisted token at [{}]; proceeding as unauthenticated", request.getRequestURI());
            filterChain.doFilter(request, response);
            return;
        }

        try {
            if (jwtService.validateJwtToken(jwt)) {
                String hotdropId = jwtService.extractHotdropId(jwt);

                if (hotdropId != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                    UserDetails userDetails = this.userDetailsService.loadUserByUsername(hotdropId);

                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities()
                    );
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        } catch (org.springframework.security.authentication.LockedException e) {
            log.warn("Access blocked: user is banned at [{}]", request.getRequestURI());
            SecurityContextHolder.clearContext();
            writeBannedResponse(response, request.getRequestURI());
            return;
        } catch (Exception e) {
            log.warn("Authentication failed for token: {}", e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    private void writeBannedResponse(HttpServletResponse response, String path) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiErrorResponseDto errorDto = errorMapper.toApiErrorResponseDto(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "Your account has been banned.",
                path,
                null
        );

        response.getWriter().write(objectMapper.writeValueAsString(errorDto));
    }

    private String extractJwtFromCookie(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if ("accessToken".equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void writeUnauthorizedResponse(HttpServletResponse response, String path) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiErrorResponseDto errorDto = errorMapper.toApiErrorResponseDto(HttpStatus.UNAUTHORIZED.value(), HttpStatus.UNAUTHORIZED.getReasonPhrase(), "Session has expired or logged out. Please login again.", path, null);

        response.getWriter().write(objectMapper.writeValueAsString(errorDto));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/auth/set-password")
                || path.startsWith("/auth/change-password")
                || path.startsWith("/auth/logout-all")) {
            return false;
        }
        return path.startsWith("/auth/") || path.startsWith("/public/") || path.startsWith("/actuator/");
    }
}

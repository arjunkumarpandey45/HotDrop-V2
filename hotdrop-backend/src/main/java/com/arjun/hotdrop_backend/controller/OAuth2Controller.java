package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.dto.AuthResultDto;
import com.arjun.hotdrop_backend.dto.LinkedAccountsSummaryDto;
import com.arjun.hotdrop_backend.dto.LoginResponseDto;
import com.arjun.hotdrop_backend.dto.OAuthExchangeRequestDto;
import com.arjun.hotdrop_backend.dto.OAuthLinkRequestDto;
import com.arjun.hotdrop_backend.dto.OAuthUnlinkRequestDto;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.OAuth2AccountService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.utils.CookieUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;

@Slf4j
@RestController
public class OAuth2Controller {

    private final OAuth2AccountService oAuth2AccountService;
    private final CookieProperties cookieProperties;
    private JwtService jwtService;
    private RefreshTokenService refreshTokenService;

    @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendUrl;

    @Autowired
    public OAuth2Controller(OAuth2AccountService oAuth2AccountService, CookieProperties cookieProperties) {
        this.oAuth2AccountService = oAuth2AccountService;
        this.cookieProperties = cookieProperties != null ? cookieProperties : new CookieProperties();
    }

    public OAuth2Controller(OAuth2AccountService oAuth2AccountService) {
        this(oAuth2AccountService, new CookieProperties());
    }

    @Autowired(required = false)
    public void setTokenExpirationServices(JwtService jwtService, RefreshTokenService refreshTokenService) {
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
    }

    private boolean isSecure(HttpServletRequest request) {
        return (cookieProperties != null && cookieProperties.isSecure()) ||
                (request != null && request.isSecure()) ||
                (frontendUrl != null && frontendUrl.startsWith("https://"));
    }

    @RateLimited(capacity = 10, refillTokens = 10, refillDurationSeconds = 60)
    @PostMapping("/auth/oauth2/exchange")
    public ResponseEntity<LoginResponseDto> exchangeCode(
            @Valid @RequestBody OAuthExchangeRequestDto requestDto,
            HttpServletRequest request) {
        log.info("Processing OAuth code request.");
        AuthResultDto authResult = oAuth2AccountService.exchangeCode(requestDto.getCode());
        return buildAuthResponse(authResult, isSecure(request));
    }

    @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 60)
    @PostMapping("/auth/oauth2/link")
    public ResponseEntity<LoginResponseDto> linkAccountWithPassword(
            @Valid @RequestBody OAuthLinkRequestDto requestDto,
            HttpServletRequest request,
            HttpServletResponse response) {
        log.info("Processing OAuth link request.");

        String token = requestDto.getToken();
        if (token == null || token.isBlank()) {
            token = CookieUtils.extractCookie(request, "oauth2_link_token");
        }

        AuthResultDto authResult = oAuth2AccountService.linkAccountWithPassword(token, requestDto.getPassword());

        ResponseCookie clearLinkCookie = ResponseCookie.from("oauth2_link_token", "")
                .httpOnly(true)
                .secure(isSecure(request))
                .path("/")
                .maxAge(0)
                .sameSite(cookieProperties.getSameSite())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, clearLinkCookie.toString());

        return buildAuthResponse(authResult, isSecure(request));
    }

    @GetMapping("/users/oauth2/accounts")
    public ResponseEntity<LinkedAccountsSummaryDto> getLinkedAccounts(
            @AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        LinkedAccountsSummaryDto summary = oAuth2AccountService.getLinkedAccountsSummary(userDetails.getUsername());
        return ResponseEntity.ok(summary);
    }

    @DeleteMapping("/users/oauth2/unlink/{provider}")
    public ResponseEntity<Map<String, String>> unlinkProvider(
            @PathVariable String provider,
            @RequestBody(required = false) OAuthUnlinkRequestDto requestDto,
            @AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        AuthProvider authProvider;
        try {
            authProvider = AuthProvider.valueOf(provider.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid authentication provider: " + provider));
        }

        String password = requestDto != null ? requestDto.getPassword() : null;
        if (password != null) {
            oAuth2AccountService.unlinkAccount(userDetails.getUsername(), authProvider, password);
        } else {
            oAuth2AccountService.unlinkAccount(userDetails.getUsername(), authProvider);
        }
        return ResponseEntity.ok(Map.of("message", "Successfully disconnected " + authProvider.name()));
    }

    private ResponseEntity<LoginResponseDto> buildAuthResponse(AuthResultDto authResult, boolean secure) {
        boolean effectiveSecure = secure || (cookieProperties != null && cookieProperties.isSecure());
        long accessMaxAge = jwtService != null ? jwtService.getJwtExpirationSeconds() : CookieUtils.DEFAULT_ACCESS_MAX_AGE_SECONDS;
        long refreshMaxAge = refreshTokenService != null ? refreshTokenService.getRefreshExpirationSeconds() : CookieUtils.DEFAULT_REFRESH_MAX_AGE_SECONDS;

        ResponseCookie accessCookie = CookieUtils.buildAccessTokenCookie(
                authResult.getAccessToken(), accessMaxAge, effectiveSecure, cookieProperties);

        ResponseCookie refreshCookie = CookieUtils.buildRefreshTokenCookie(
                authResult.getRefreshToken(), refreshMaxAge, effectiveSecure, cookieProperties);

        log.info("User {} logged in with OAuth.", authResult.getLoginResponse().getHotdropId());

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, accessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(authResult.getLoginResponse());
    }
}

package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.service.AuthService;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;

import com.arjun.hotdrop_backend.filter.CsrfProtectionFilter;
import com.arjun.hotdrop_backend.utils.CookieUtils;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;

    private final JwtService jwtService;
    private final CookieProperties cookieProperties;
    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> getCsrfToken(HttpServletRequest request) {
        Object attr = request.getAttribute(CsrfProtectionFilter.CSRF_TOKEN_ATTR);
        String token = attr instanceof String s && !s.isBlank()
                ? s
                : CookieUtils.extractCookie(request, CsrfProtectionFilter.CSRF_COOKIE_NAME);
        if (token == null || token.isBlank()) {
            token = TokenHashUtils.generateSecureToken();
        }
        return ResponseEntity.ok(Map.of("csrfToken", token));
    }

    @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 300)
    @PostMapping("/signup")
    public ResponseEntity<UserResponseDto> signup(@Valid @RequestBody RegisterRequestDto registerRequestDto) {
        log.info("Signing up user {} with email: {}", registerRequestDto.getHotdropId(), MaskUtils.maskEmail(registerRequestDto.getEmail()));
        UserResponseDto responseDto = authService.register(registerRequestDto);
        log.info("Registered user: {}", registerRequestDto.getHotdropId());
        return ResponseEntity.status(HttpStatus.CREATED).body(responseDto);
    }
@PostMapping("/resend-email")
@RateLimited(capacity = 2, refillTokens = 2, refillDurationSeconds = 300)
public ResponseEntity<String> resendVerifyEmail(@Valid @RequestBody ReVerificationEmailDto reVerificationEmailDto){
    log.info("Resending verification email to: {}", MaskUtils.maskEmail(reVerificationEmailDto.getEmail()));
        authService.reVerifyEmail(reVerificationEmailDto.getEmail());
    log.info("Sent verification link to: {}", MaskUtils.maskEmail(reVerificationEmailDto.getEmail()));
        return ResponseEntity.ok("Verification Link Sent To Your Email");
}
    @RateLimited(capacity = 3, refillTokens = 3, refillDurationSeconds = 60)
    @GetMapping("/verify-email")
    public ResponseEntity<String> verifyEmail(@RequestParam String token) {
        log.info("Verifying email address.");
        String message = authService.verifyEmail(token);
        log.info("Email verification result: {}", message);
        return ResponseEntity.ok(message);
    }

    private boolean isSecure(HttpServletRequest request) {
        return CookieUtils.resolveIsSecure(cookieProperties, request);
    }

    @RateLimited(capacity = 10, refillTokens = 10, refillDurationSeconds = 60)
    @PostMapping("/login")
    public ResponseEntity<LoginResponseDto> login(@Valid @RequestBody LoginRequestDto loginRequestDto,
                                                  HttpServletRequest request) {
        log.info("Logging in user: {}", MaskUtils.maskIdentifier(loginRequestDto.getHotdropIdOrEmail()));
        AuthResultDto authResult = authService.login(loginRequestDto);
        boolean secure = isSecure(request);
        ResponseCookie accessCookie = CookieUtils.buildAccessTokenCookie(
                authResult.getAccessToken(), jwtService.getJwtExpirationSeconds(), secure, cookieProperties);

        ResponseCookie refreshCookie = CookieUtils.buildRefreshTokenCookie(
                authResult.getRefreshToken(), refreshTokenService.getRefreshExpirationSeconds(), secure, cookieProperties);
        log.info("User logged in successfully: {}", authResult.getLoginResponse().getHotdropId());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, accessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(authResult.getLoginResponse());
    }
    @RateLimited(capacity = 20, refillTokens = 20, refillDurationSeconds = 60, failOpen = true)
    @PostMapping("/refresh")
    public ResponseEntity<?> refreshToken(HttpServletRequest request) {
        log.info("Refreshing access token.");
        String refreshTokenFromCookie = CookieUtils.extractCookie(request, CookieUtils.REFRESH_TOKEN_COOKIE);

        if (refreshTokenFromCookie == null || refreshTokenFromCookie.isBlank()) {
            log.warn("Cannot refresh token because the cookie is missing.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Refresh token is missing."));
        }
        RefreshToken newRefreshToken = refreshTokenService.verifyAndRotate(refreshTokenFromCookie);
        String newAccessToken = jwtService.generateTokenFromHotdropId(newRefreshToken.getUser().getHotdropId());

        boolean secure = isSecure(request);

        ResponseCookie newAccessCookie = CookieUtils.buildAccessTokenCookie(
                newAccessToken, jwtService.getJwtExpirationSeconds(), secure, cookieProperties);

        ResponseCookie newRefreshCookie = CookieUtils.buildRefreshTokenCookie(
                newRefreshToken.getToken(), refreshTokenService.getRefreshExpirationSeconds(), secure, cookieProperties);

        log.info("Refreshed access token successfully for user: {}", newRefreshToken.getUser().getHotdropId());

        var responseBuilder = ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, newAccessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, newRefreshCookie.toString());

        if (CookieUtils.countCookies(request, CookieUtils.REFRESH_TOKEN_COOKIE) > 1) {
            responseBuilder.header(
                    HttpHeaders.SET_COOKIE,
                    CookieUtils.clearLegacyRefreshTokenCookie(secure, cookieProperties).toString()
            );
        }

        return responseBuilder.body(Map.of("message", "Token refreshed successfully."));
    }

    @RateLimited(capacity = 3, refillTokens = 3, refillDurationSeconds = 300)
    @PostMapping("/forgot-password")
    public ResponseEntity<String> forgotPassword(@Valid @RequestBody ForgotPasswordRequestDto requestDto) {
        log.info("Sending password reset code to: {}", MaskUtils.maskEmail(requestDto.getEmail()));
        authService.sendForgotPasswordOtp(requestDto);
        log.info("Sent password reset code to: {}", MaskUtils.maskEmail(requestDto.getEmail()));
        return ResponseEntity.ok("OTP sent to Your E-Mail ");
    }

    @RateLimited(capacity = 4, refillTokens = 4, refillDurationSeconds = 60)
    @PostMapping("/verify-otp")
    public ResponseEntity<String> resetPassword(@Valid @RequestBody ResetPasswordDto resetPasswordDto) {
        log.info("Resetting password for: {}", MaskUtils.maskEmail(resetPasswordDto.getEmail()));
        authService.resetPasswordWithOtp(resetPasswordDto);
        log.info("Password reset successfully for: {}", MaskUtils.maskEmail(resetPasswordDto.getEmail()));
        return ResponseEntity.ok("Password reset successfully");
    }

    @RateLimited(capacity = 20, refillTokens = 20, refillDurationSeconds = 60, failOpen = true)
    @PostMapping("/logout")
    public ResponseEntity<String> logout(
            @CookieValue(name = "accessToken", required = false) String accessToken,
            @CookieValue(name = "refreshToken", required = false) String refreshToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            HttpServletRequest request
    ) {
        log.info("Logging out user.");

        String effectiveAccessToken = CookieUtils.extractAccessToken(request, accessToken, authHeader);
        authService.logout(effectiveAccessToken, refreshToken);

        boolean secure = isSecure(request);

        ResponseCookie clearAccessCookie = CookieUtils.clearAccessTokenCookie(secure, cookieProperties);
        ResponseCookie clearRefreshCookie = CookieUtils.clearRefreshTokenCookie(secure, cookieProperties);

        log.info("User logged out successfully.");
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearAccessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie.toString())
                .header(HttpHeaders.SET_COOKIE, CookieUtils.clearLegacyRefreshTokenCookie(secure, cookieProperties).toString())
                .body("Logged out successfully");
    }

    @RateLimited(capacity = 10, refillTokens = 10, refillDurationSeconds = 60, failOpen = true)
    @PostMapping("/logout-all")
    public ResponseEntity<Map<String, String>> logoutAll(
            @CookieValue(name = "accessToken", required = false) String accessToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @AuthenticationPrincipal UserDetails userDetails,
            HttpServletRequest request
    ) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String effectiveAccessToken = CookieUtils.extractAccessToken(request, accessToken, authHeader);
        authService.logoutAll(userDetails.getUsername(), effectiveAccessToken);

        boolean secure = isSecure(request);
        ResponseCookie clearAccessCookie = CookieUtils.clearAccessTokenCookie(secure, cookieProperties);
        ResponseCookie clearRefreshCookie = CookieUtils.clearRefreshTokenCookie(secure, cookieProperties);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearAccessCookie.toString())
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie.toString())
                .header(HttpHeaders.SET_COOKIE, CookieUtils.clearLegacyRefreshTokenCookie(secure, cookieProperties).toString())
                .body(Map.of("message", "Logged out from all devices successfully."));
    }

    @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 60)
    @PostMapping("/set-password")
    public ResponseEntity<Map<String, String>> setPassword(
            @Valid @RequestBody SetPasswordRequestDto requestDto,
            @AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        log.info("Setting password for user: {}", userDetails.getUsername());
        authService.setPassword(userDetails.getUsername(), requestDto);
        return ResponseEntity.ok(Map.of("message", "Password set successfully."));
    }

    @RateLimited(capacity = 5, refillTokens = 5, refillDurationSeconds = 60)
    @PostMapping("/change-password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody ChangePasswordRequestDto requestDto,
            @AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        log.info("Changing password for user: {}", userDetails.getUsername());
        authService.changePassword(userDetails.getUsername(), requestDto);
        return ResponseEntity.ok(Map.of("message", "Password changed successfully."));
    }
}

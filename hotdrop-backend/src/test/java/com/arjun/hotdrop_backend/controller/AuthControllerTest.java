package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.service.AuthService;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AuthService authService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private JwtService jwtService;

    @Mock
    private CookieProperties cookieProperties;

    @InjectMocks
    private AuthController authController;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        ErrorMapper errorMapper = new ErrorMapper();
        lenient().when(cookieProperties.getSameSite()).thenReturn("Lax");
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(errorMapper))
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String username) {
        UserDetails userDetails = new org.springframework.security.core.userdetails.User(username, "password", Collections.emptyList());
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    @DisplayName("POST /auth/login with COOKIE_SECURE=false creates non-secure cookies with correct attributes")
    void testLogin_CookieSecureFalse() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(false);

        LoginRequestDto requestDto = new LoginRequestDto();
        requestDto.setHotdropIdOrEmail("johndoe");
        requestDto.setPassword("Password123");

        LoginResponseDto loginResponse = LoginResponseDto.builder()
                .hotdropId("johndoe")
                .email("john@example.com")
                .roles(List.of("ROLE_USER"))
                .build();

        AuthResultDto authResult = AuthResultDto.builder()
                .accessToken("access-token-123")
                .refreshToken("refresh-token-456")
                .loginResponse(loginResponse)
                .build();

        when(authService.login(any(LoginRequestDto.class))).thenReturn(authResult);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", "access-token-123"))
                .andExpect(cookie().secure("accessToken", false))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().maxAge("accessToken", 15 * 60))
                .andExpect(cookie().path("accessToken", "/"))
                .andExpect(cookie().value("refreshToken", "refresh-token-456"))
                .andExpect(cookie().secure("refreshToken", false))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().maxAge("refreshToken", 7 * 24 * 60 * 60))
                .andExpect(cookie().path("refreshToken", "/auth"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Lax")))
                .andExpect(jsonPath("$.hotdropId").value("johndoe"))
                .andExpect(jsonPath("$.email").value("john@example.com"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        verify(authService).login(any(LoginRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/login with COOKIE_SECURE=true creates secure cookies")
    void testLogin_CookieSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);

        LoginRequestDto requestDto = new LoginRequestDto();
        requestDto.setHotdropIdOrEmail("johndoe");
        requestDto.setPassword("Password123");

        LoginResponseDto loginResponse = LoginResponseDto.builder()
                .hotdropId("johndoe")
                .email("john@example.com")
                .roles(List.of("ROLE_USER"))
                .build();

        AuthResultDto authResult = AuthResultDto.builder()
                .accessToken("access-token-123")
                .refreshToken("refresh-token-456")
                .loginResponse(loginResponse)
                .build();

        when(authService.login(any(LoginRequestDto.class))).thenReturn(authResult);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().httpOnly("refreshToken", true));

        verify(authService).login(any(LoginRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/refresh with COOKIE_SECURE=false creates non-secure rotated cookies")
    void testRefreshToken_CookieSecureFalse() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(false);

        User user = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("johndoe")
                .email("john@example.com")
                .build();

        RefreshToken rotatedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .token("new-refresh-token-789")
                .expiryDate(Instant.now().plusSeconds(3600))
                .user(user)
                .build();

        when(refreshTokenService.verifyAndRotate("old-refresh-token")).thenReturn(rotatedToken);
        when(jwtService.generateTokenFromHotdropId("johndoe")).thenReturn("new-access-token-999");

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("refreshToken", "old-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", "new-access-token-999"))
                .andExpect(cookie().secure("accessToken", false))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().maxAge("accessToken", 15 * 60))
                .andExpect(cookie().path("accessToken", "/"))
                .andExpect(cookie().value("refreshToken", "new-refresh-token-789"))
                .andExpect(cookie().secure("refreshToken", false))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().maxAge("refreshToken", 7 * 24 * 60 * 60))
                .andExpect(cookie().path("refreshToken", "/auth"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Lax")))
                .andExpect(jsonPath("$.message").value("Token refreshed successfully."));

        verify(refreshTokenService).verifyAndRotate("old-refresh-token");
        verify(jwtService).generateTokenFromHotdropId("johndoe");
    }

    @Test
    @DisplayName("POST /auth/refresh with COOKIE_SECURE=true creates secure rotated cookies")
    void testRefreshToken_CookieSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);

        User user = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("johndoe")
                .email("john@example.com")
                .build();

        RefreshToken rotatedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .token("new-refresh-token-789")
                .expiryDate(Instant.now().plusSeconds(3600))
                .user(user)
                .build();

        when(refreshTokenService.verifyAndRotate("old-refresh-token")).thenReturn(rotatedToken);
        when(jwtService.generateTokenFromHotdropId("johndoe")).thenReturn("new-access-token-999");

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("refreshToken", "old-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().httpOnly("refreshToken", true));
    }

    @Test
    @DisplayName("POST /auth/refresh should return 401 when refreshToken cookie is missing")
    void testRefreshToken_MissingCookie() throws Exception {
        mockMvc.perform(post("/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token is missing."));

        verifyNoInteractions(refreshTokenService);
        verifyNoInteractions(jwtService);
    }

    @Test
    @DisplayName("POST /auth/refresh should return 401 with actual token error message when token is expired")
    void testRefreshToken_ExpiredToken_PreservesErrorMessage() throws Exception {
        when(refreshTokenService.verifyAndRotate("expired-token"))
                .thenThrow(new BadCredentialsException("Refresh token has expired. Please login again."));

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("refreshToken", "expired-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token has expired. Please login again."));
    }

    @Test
    @DisplayName("POST /auth/login, /auth/refresh, /auth/logout over HTTPS set Secure=true even if cookieProperties.isSecure() is false")
    void testHttpsRequestForcesSecureCookiesInAuthController() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(false);

        LoginRequestDto requestDto = new LoginRequestDto();
        requestDto.setHotdropIdOrEmail("johndoe");
        requestDto.setPassword("Password123");

        LoginResponseDto loginResponse = LoginResponseDto.builder()
                .hotdropId("johndoe")
                .email("john@example.com")
                .roles(List.of("ROLE_USER"))
                .build();
        AuthResultDto authResult = AuthResultDto.builder()
                .accessToken("access-https")
                .refreshToken("refresh-https")
                .loginResponse(loginResponse)
                .build();
        when(authService.login(any(LoginRequestDto.class))).thenReturn(authResult);

        mockMvc.perform(post("/auth/login")
                        .secure(true)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true));

        User user = User.builder().id(UUID.randomUUID()).hotdropId("johndoe").email("john@example.com").build();
        RefreshToken rotatedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .token("rotated-https")
                .expiryDate(Instant.now().plusSeconds(3600))
                .user(user)
                .build();
        when(refreshTokenService.verifyAndRotate("refresh-https")).thenReturn(rotatedToken);
        when(jwtService.generateTokenFromHotdropId("johndoe")).thenReturn("new-access-https");

        mockMvc.perform(post("/auth/refresh")
                        .secure(true)
                        .cookie(new Cookie("refreshToken", "refresh-https")))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true));

        mockMvc.perform(post("/auth/logout")
                        .secure(true)
                        .cookie(new Cookie("accessToken", "new-access-https"),
                                new Cookie("refreshToken", "rotated-https")))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true));
    }

    @Test
    @DisplayName("POST /auth/logout with COOKIE_SECURE=false clears both cookies with compatible non-secure attributes")
    void testLogout_CookieSecureFalse() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(false);

        mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie("accessToken", "token-to-clear"),
                                new Cookie("refreshToken", "refresh-to-clear")))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", ""))
                .andExpect(cookie().maxAge("accessToken", 0))
                .andExpect(cookie().secure("accessToken", false))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().path("accessToken", "/"))
                .andExpect(cookie().value("refreshToken", ""))
                .andExpect(cookie().maxAge("refreshToken", 0))
                .andExpect(cookie().secure("refreshToken", false))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().path("refreshToken", "/auth"))
                .andExpect(content().string("Logged out successfully"));

        verify(authService).logout("token-to-clear", "refresh-to-clear");
    }

    @Test
    @DisplayName("POST /auth/logout with COOKIE_SECURE=true clears both cookies with compatible secure attributes")
    void testLogout_CookieSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);

        mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie("accessToken", "token-to-clear"),
                                new Cookie("refreshToken", "refresh-to-clear")))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", ""))
                .andExpect(cookie().maxAge("accessToken", 0))
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().value("refreshToken", ""))
                .andExpect(cookie().maxAge("refreshToken", 0))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(content().string("Logged out successfully"));

        verify(authService).logout("token-to-clear", "refresh-to-clear");
    }

    @Test
    @DisplayName("POST /auth/login with production cross-site settings (SameSite=None, Secure=true) issues correct cookies")
    void testLogin_ProductionCrossSite_SameSiteNoneSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);
        when(cookieProperties.getSameSite()).thenReturn("None");

        LoginRequestDto requestDto = new LoginRequestDto();
        requestDto.setHotdropIdOrEmail("johndoe");
        requestDto.setPassword("Password123");

        LoginResponseDto loginResponse = LoginResponseDto.builder()
                .hotdropId("johndoe")
                .email("john@example.com")
                .roles(List.of("ROLE_USER"))
                .build();

        AuthResultDto authResult = AuthResultDto.builder()
                .accessToken("access-token-123")
                .refreshToken("refresh-token-456")
                .loginResponse(loginResponse)
                .build();

        when(authService.login(any(LoginRequestDto.class))).thenReturn(authResult);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=None")));

        verify(authService).login(any(LoginRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/refresh with production cross-site settings (SameSite=None, Secure=true) issues correct rotated cookies")
    void testRefreshToken_ProductionCrossSite_SameSiteNoneSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);
        when(cookieProperties.getSameSite()).thenReturn("None");

        User user = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("johndoe")
                .email("john@example.com")
                .build();

        RefreshToken rotatedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .token("new-refresh-token-789")
                .expiryDate(Instant.now().plusSeconds(3600))
                .user(user)
                .build();

        when(refreshTokenService.verifyAndRotate("old-refresh-token")).thenReturn(rotatedToken);
        when(jwtService.generateTokenFromHotdropId("johndoe")).thenReturn("new-access-token-999");

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("refreshToken", "old-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(cookie().httpOnly("accessToken", true))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=None")));
    }

    @Test
    @DisplayName("POST /auth/logout with production cross-site settings (SameSite=None, Secure=true) clears cookies with matching attributes")
    void testLogout_ProductionCrossSite_SameSiteNoneSecureTrue() throws Exception {
        when(cookieProperties.isSecure()).thenReturn(true);
        when(cookieProperties.getSameSite()).thenReturn("None");

        mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie("accessToken", "token-to-clear"),
                                new Cookie("refreshToken", "refresh-to-clear")))
                .andExpect(status().isOk())
                .andExpect(cookie().value("accessToken", ""))
                .andExpect(cookie().maxAge("accessToken", 0))
                .andExpect(cookie().secure("accessToken", true))
                .andExpect(cookie().value("refreshToken", ""))
                .andExpect(cookie().maxAge("refreshToken", 0))
                .andExpect(cookie().secure("refreshToken", true))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=None")));

        verify(authService).logout("token-to-clear", "refresh-to-clear");
    }

    @Test
    @DisplayName("POST /auth/set-password should return 200 when authenticated and input valid")
    void testSetPassword_Success() throws Exception {
        authenticateAs("johndoe");

        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("Secret123")
                .confirmPassword("Secret123")
                .build();

        doNothing().when(authService).setPassword(eq("johndoe"), any(SetPasswordRequestDto.class));

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password set successfully."));

        verify(authService).setPassword(eq("johndoe"), any(SetPasswordRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/set-password should return 401 when unauthenticated")
    void testSetPassword_Unauthenticated() throws Exception {
        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("Secret123")
                .confirmPassword("Secret123")
                .build();

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/set-password should return 400 when validation fails (short password)")
    void testSetPassword_ValidationFailure() throws Exception {
        authenticateAs("johndoe");

        SetPasswordRequestDto requestDto = SetPasswordRequestDto.builder()
                .newPassword("123")
                .confirmPassword("123")
                .build();

        mockMvc.perform(post("/auth/set-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/change-password should return 200 when authenticated and valid")
    void testChangePassword_Success() throws Exception {
        authenticateAs("johndoe");

        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("OldPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        doNothing().when(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password changed successfully."));

        verify(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/change-password should return 401 when unauthenticated")
    void testChangePassword_Unauthenticated() throws Exception {
        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("OldPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("POST /auth/change-password should return 401 when current password is wrong")
    void testChangePassword_BadCredentials() throws Exception {
        authenticateAs("johndoe");

        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("WrongPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        doThrow(new BadCredentialsException("Current password is incorrect."))
                .when(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized());

        verify(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));
    }

    @Test
    @DisplayName("POST /auth/change-password with wrong current password preserves specific error message")
    void testChangePassword_BadCredentials_PreservesMessage() throws Exception {
        authenticateAs("johndoe");

        ChangePasswordRequestDto requestDto = ChangePasswordRequestDto.builder()
                .currentPassword("WrongPass123")
                .newPassword("NewPass123")
                .confirmPassword("NewPass123")
                .build();

        doThrow(new BadCredentialsException("Current password is incorrect."))
                .when(authService).changePassword(eq("johndoe"), any(ChangePasswordRequestDto.class));

        mockMvc.perform(post("/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Current password is incorrect."));
    }

    @Test
    @DisplayName("POST /auth/refresh for banned user returns 403 Forbidden with ACCOUNT_BANNED errorCode")
    void testRefreshToken_BannedUser_Returns403() throws Exception {
        when(refreshTokenService.verifyAndRotate("banned-refresh-token"))
                .thenThrow(new AccountBannedException("Your account has been banned."));

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("refreshToken", "banned-refresh-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_BANNED"))
                .andExpect(jsonPath("$.message").value("Your account has been banned."));
    }

    @Test
    @DisplayName("POST /auth/logout with Authorization Bearer header passes token to authService.logout")
    void testLogout_WithBearerHeader_BlacklistsToken() throws Exception {
        mockMvc.perform(post("/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer bearer-access-token")
                        .cookie(new Cookie("refreshToken", "refresh-123")))
                .andExpect(status().isOk())
                .andExpect(content().string("Logged out successfully"));

        verify(authService).logout("bearer-access-token", "refresh-123");
    }

    @Test
    @DisplayName("POST /auth/logout-all revokes all sessions and clears auth cookies")
    void testLogoutAll_Authenticated_Success() throws Exception {
        authenticateAs("johndoe");

        mockMvc.perform(post("/auth/logout-all")
                        .cookie(new Cookie("accessToken", "access-123")))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge("accessToken", 0))
                .andExpect(cookie().maxAge("refreshToken", 0))
                .andExpect(cookie().path("refreshToken", "/auth"))
                .andExpect(jsonPath("$.message").value("Logged out from all devices successfully."));

        verify(authService).logoutAll("johndoe", "access-123");
    }

    @Test
    @DisplayName("GET /auth/csrf returns csrfToken JSON")
    void testGetCsrfToken_ReturnsToken() throws Exception {
        mockMvc.perform(get("/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.csrfToken").isNotEmpty());
    }

    @Test
    @DisplayName("POST /auth/signup forwards optional location field to authService")
    void testSignup_WithLocation_ForwardsLocation() throws Exception {
        RegisterRequestDto requestDto = new RegisterRequestDto();
        requestDto.setFirstName("Arjun");
        requestDto.setLastName("Pandey");
        requestDto.setHotdropId("arjun_loc");
        requestDto.setEmail("arjun.loc@example.com");
        requestDto.setPassword("Password123");
        requestDto.setLocation("Delhi, India");

        when(authService.register(any(RegisterRequestDto.class)))
                .thenReturn(UserResponseDto.builder().hotdropId("arjun_loc").build());

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated());

        verify(authService).register(argThat(req -> "Delhi, India".equals(req.getLocation())));
    }

    @Test
    @DisplayName("POST /auth/login rejects location exceeding 150 characters")
    void testLogin_LocationTooLong_Returns400() throws Exception {
        LoginRequestDto requestDto = new LoginRequestDto();
        requestDto.setHotdropIdOrEmail("johndoe");
        requestDto.setPassword("Password123");
        requestDto.setLocation("x".repeat(151));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.location").value("Location cannot exceed 150 characters"));
    }
}

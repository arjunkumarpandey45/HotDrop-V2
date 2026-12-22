package com.arjun.hotdrop_backend.security.oauth2;

import com.arjun.hotdrop_backend.dto.AuthResultDto;
import com.arjun.hotdrop_backend.dto.LoginResponseDto;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.Role;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.entity.UserOAuthAccount;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.error.ApiErrorResponseDto;
import com.arjun.hotdrop_backend.error.GlobalExceptionHandler;
import com.arjun.hotdrop_backend.mapper.AuthMapper;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.repository.RoleRepo;
import com.arjun.hotdrop_backend.repository.UserOAuthAccountRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.security.oauth2.user.GoogleOAuth2UserInfo;
import com.arjun.hotdrop_backend.security.oauth2.user.OAuth2UserInfo;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.arjun.hotdrop_backend.service.impl.OAuth2AccountServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleAccountLinkingTest {

    @Mock
    private UserOAuthAccountRepo userOAuthAccountRepo;
    @Mock
    private UserRepo userRepo;
    @Mock
    private RoleRepo roleRepo;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private AuthMapper authMapper;
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private TokenBlacklistService tokenBlacklistService;

    @Mock
    private com.arjun.hotdrop_backend.service.OAuth2AccountService mockOAuth2AccountService;

    private ObjectMapper objectMapper;
    private OAuth2AccountServiceImpl oAuth2AccountService;
    private HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;
    private OAuth2AuthenticationSuccessHandler successHandler;
    private OAuth2AuthenticationFailureHandler failureHandler;
    private GlobalExceptionHandler globalExceptionHandler;

    private User currentUser;
    private User otherUser;
    private Role userRole;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        oAuth2AccountService = new OAuth2AccountServiceImpl(
                userOAuthAccountRepo,
                userRepo,
                roleRepo,
                passwordEncoder,
                jwtService,
                refreshTokenService,
                authMapper,
                redisTemplate,
                objectMapper
        );

        authorizationRequestRepository = new HttpCookieOAuth2AuthorizationRequestRepository(
                redisTemplate,
                jwtService,
                userRepo,
                tokenBlacklistService
        );

        successHandler = new OAuth2AuthenticationSuccessHandler(
                mockOAuth2AccountService,
                authorizationRequestRepository
        );
        ReflectionTestUtils.setField(successHandler, "frontendUrl", "http://localhost:5173");

        failureHandler = new OAuth2AuthenticationFailureHandler(authorizationRequestRepository);
        ReflectionTestUtils.setField(failureHandler, "frontendUrl", "http://localhost:5173");

        ErrorMapper errorMapper = new ErrorMapper();
        globalExceptionHandler = new GlobalExceptionHandler(errorMapper);

        userRole = Role.builder().id(UUID.randomUUID()).roleName(RoleType.USER).build();

        currentUser = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("currentuser")
                .email("user@example.com")
                .firstName("Current")
                .lastName("User")
                .password("$2a$10$hashedpassword")
                .emailVerified(true)
                .banned(false)
                .roles(Set.of(userRole))
                .build();

        otherUser = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("otheruser")
                .email("other@example.com")
                .firstName("Other")
                .lastName("User")
                .password("$2a$10$otherpassword")
                .emailVerified(true)
                .banned(false)
                .roles(Set.of(userRole))
                .build();
    }

    // =========================================================================
    // Rule A: Logged-in users cannot link Google
    // =========================================================================

    @Test
    @DisplayName("Rule A: Authenticated user initiating OAuth2 linking is rejected with linking_prohibited")
    void shouldRejectAccountLinkingWhenInitiatedByAuthenticatedUser() {
        OAuth2UserInfo userInfo = new GoogleOAuth2UserInfo(Map.of(
                "sub", "google-sub-100",
                "email", "user@example.com",
                "email_verified", true
        ));

        assertThatThrownBy(() -> oAuth2AccountService.processOAuth2User(userInfo, AuthProvider.GOOGLE, currentUser.getId()))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Account linking cannot be initiated by an authenticated user")
                .satisfies(ex -> {
                    OAuth2AuthenticationException oauthEx = (OAuth2AuthenticationException) ex;
                    assertThat(oauthEx.getError().getErrorCode()).isEqualTo("linking_prohibited");
                });

        verify(userOAuthAccountRepo, never()).save(any());
        verify(userRepo, never()).save(any());
    }

    @Test
    @DisplayName("Rule A: Authorization request initiation with action=link is rejected with linking_prohibited")
    void shouldRejectAuthorizationRequestWhenActionIsLink() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("action", "link");
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("dummy-client")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("state-link-abc")
                .build();

        when(redisTemplate.delete(anyString())).thenReturn(true);

        assertThatThrownBy(() -> authorizationRequestRepository.saveAuthorizationRequest(authRequest, request, response))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Account linking cannot be initiated by an authenticated user")
                .satisfies(ex -> {
                    OAuth2AuthenticationException oauthEx = (OAuth2AuthenticationException) ex;
                    assertThat(oauthEx.getError().getErrorCode()).isEqualTo("linking_prohibited");
                });

        verify(redisTemplate).delete(OAuth2AccountServiceImpl.LINK_INTENT_PREFIX + "state-link-abc");
        verify(redisTemplate).delete(OAuth2AccountServiceImpl.LINK_UNAUTHORIZED_PREFIX + "state-link-abc");
    }

    @Test
    @DisplayName("Rule A: Authorization request initiation by authenticated user is rejected with linking_prohibited")
    void shouldRejectAuthorizationRequestWhenUserIsAuthenticated() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new jakarta.servlet.http.Cookie("accessToken", "valid-user-jwt"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("dummy-client")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("state-auth-user")
                .build();

        when(tokenBlacklistService.isTokenBlacklisted("valid-user-jwt")).thenReturn(false);
        when(jwtService.validateJwtToken("valid-user-jwt")).thenReturn(true);
        when(jwtService.extractHotdropId("valid-user-jwt")).thenReturn("currentuser");
        when(userRepo.findByHotdropId("currentuser")).thenReturn(Optional.of(currentUser));
        when(redisTemplate.delete(anyString())).thenReturn(true);

        assertThatThrownBy(() -> authorizationRequestRepository.saveAuthorizationRequest(authRequest, request, response))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Account linking cannot be initiated by an authenticated user")
                .satisfies(ex -> {
                    OAuth2AuthenticationException oauthEx = (OAuth2AuthenticationException) ex;
                    assertThat(oauthEx.getError().getErrorCode()).isEqualTo("linking_prohibited");
                });
    }

    @Test
    @DisplayName("Rule A: Stale linking intent in Redis is purged and rejected in resolveLinkingUserId")
    void shouldPurgeAndRejectStaleLinkingIntentInResolveLinkingUserId() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_UNAUTHORIZED_PREFIX + "state-stale"))
                .thenReturn(null);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_INTENT_PREFIX + "state-stale"))
                .thenReturn(currentUser.getId().toString());

        assertThatThrownBy(() -> oAuth2AccountService.resolveLinkingUserId("state-stale"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Account linking cannot be initiated by an authenticated user")
                .satisfies(ex -> {
                    OAuth2AuthenticationException oauthEx = (OAuth2AuthenticationException) ex;
                    assertThat(oauthEx.getError().getErrorCode()).isEqualTo("linking_prohibited");
                });
    }

    @Test
    @DisplayName("Rule A: resolveLinkingUserId returns null when state is blank or no intent exists")
    void shouldReturnNullWhenNoIntentExistsInResolveLinkingUserId() {
        assertThat(oAuth2AccountService.resolveLinkingUserId(null)).isNull();
        assertThat(oAuth2AccountService.resolveLinkingUserId("")).isNull();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(anyString())).thenReturn(null);

        assertThat(oAuth2AccountService.resolveLinkingUserId("valid-clean-state")).isNull();
    }

    // =========================================================================
    // Rule C: Google login / linking initiated from logged-out login page
    // =========================================================================

    @Test
    @DisplayName("Rule C: Normal authorization request succeeds for logged-out visitor")
    void shouldAllowAuthorizationRequestWhenVisitorIsLoggedOut() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("dummy-client")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("state-visitor-123")
                .build();

        authorizationRequestRepository.saveAuthorizationRequest(authRequest, request, response);

        assertThat(response.getCookie(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME))
                .isNotNull();
    }

    @Test
    @DisplayName("Rule C - Case A: Existing linked Google user logs in smoothly")
    void shouldAllowOrdinaryLoginForExistingLinkedUser() {
        OAuth2UserInfo userInfo = new GoogleOAuth2UserInfo(Map.of(
                "sub", "google-sub-linked",
                "email", "user@example.com",
                "email_verified", true
        ));

        UserOAuthAccount account = UserOAuthAccount.builder()
                .user(currentUser)
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-linked")
                .build();

        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-linked"))
                .thenReturn(Optional.of(account));

        CustomOAuth2User result = oAuth2AccountService.processOAuth2User(userInfo, AuthProvider.GOOGLE, null);

        assertThat(result.getFlowStatus()).isEqualTo(OAuthFlowStatus.AUTHENTICATED);
        assertThat(result.getUser()).isEqualTo(currentUser);
    }

    @Test
    @DisplayName("Rule C - Case B: Matching email with existing password account requires explicit link (no silent merge)")
    void shouldRequireExplicitLinkingWhenEmailMatchesExistingPasswordAccount() {
        OAuth2UserInfo userInfo = new GoogleOAuth2UserInfo(Map.of(
                "sub", "google-sub-new",
                "email", "user@example.com",
                "email_verified", true
        ));

        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-new"))
                .thenReturn(Optional.empty());
        when(userRepo.findByEmail("user@example.com"))
                .thenReturn(Optional.of(currentUser));

        CustomOAuth2User result = oAuth2AccountService.processOAuth2User(userInfo, AuthProvider.GOOGLE, null);

        assertThat(result.getFlowStatus()).isEqualTo(OAuthFlowStatus.LINK_REQUIRED);
        assertThat(result.getUser()).isEqualTo(currentUser);
        // Does NOT silently merge or attach account
        verify(userOAuthAccountRepo, never()).save(any());
    }

    @Test
    @DisplayName("Rule C - Case C: Auto-provisions new user when no matching email exists")
    void shouldAutoProvisionNewUserWhenNoMatchingEmailExists() {
        OAuth2UserInfo userInfo = new GoogleOAuth2UserInfo(Map.of(
                "sub", "google-sub-fresh",
                "email", "fresh@example.com",
                "email_verified", true,
                "name", "Fresh User",
                "picture", "https://google.com/pic.jpg"
        ));

        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-fresh"))
                .thenReturn(Optional.empty());
        when(userRepo.findByEmail("fresh@example.com")).thenReturn(Optional.empty());
        when(roleRepo.findByRoleName(RoleType.USER)).thenReturn(Optional.of(userRole));
        when(userRepo.existsByHotdropId(anyString())).thenReturn(false);

        User savedUser = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("freshuser")
                .email("fresh@example.com")
                .firstName("Fresh")
                .lastName("User")
                .roles(Set.of(userRole))
                .build();
        when(userRepo.save(any(User.class))).thenReturn(savedUser);

        CustomOAuth2User result = oAuth2AccountService.processOAuth2User(userInfo, AuthProvider.GOOGLE, null);

        assertThat(result.getFlowStatus()).isEqualTo(OAuthFlowStatus.AUTHENTICATED);
        assertThat(result.getUser()).isEqualTo(savedUser);
        verify(userOAuthAccountRepo).save(any(UserOAuthAccount.class));
    }

    // =========================================================================
    // Rule D: Strict email matching and Google verified email requirement
    // =========================================================================

    @Test
    @DisplayName("Rule D: Reject Google OAuth when Google email is unverified")
    void shouldRejectGoogleOAuthWhenEmailIsUnverified() {
        OAuth2UserInfo userInfo = new GoogleOAuth2UserInfo(Map.of(
                "sub", "google-sub-unverified",
                "email", "user@example.com",
                "email_verified", false
        ));

        assertThatThrownBy(() -> oAuth2AccountService.processOAuth2User(userInfo, AuthProvider.GOOGLE, null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Your Google email is not verified")
                .satisfies(ex -> {
                    OAuth2AuthenticationException oauthEx = (OAuth2AuthenticationException) ex;
                    assertThat(oauthEx.getError().getErrorCode()).isEqualTo("unverified_google_email");
                });

        verify(userOAuthAccountRepo, never()).save(any());
        verify(userRepo, never()).save(any());
    }

    @Test
    @DisplayName("Rule D: Explicit account linking succeeds with verified matching email and valid password")
    void shouldSuccessfullyLinkAccountWithPasswordWhenEmailMatches() throws Exception {
        String token = "link-token-xyz";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-explicit")
                .email("user@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-explicit"))
                .thenReturn(Optional.empty());

        when(jwtService.generateTokenFromHotdropId(currentUser.getHotdropId())).thenReturn("access-token-123");
        RefreshToken refreshToken = RefreshToken.builder().token("refresh-token-456").build();
        when(refreshTokenService.createRefreshToken(currentUser.getHotdropId())).thenReturn(refreshToken);

        LoginResponseDto loginResponseDto = LoginResponseDto.builder()
                .hotdropId(currentUser.getHotdropId())
                .email(currentUser.getEmail())
                .roles(List.of("USER"))
                .build();
        when(authMapper.toLoginResponseDto(eq(currentUser.getHotdropId()), eq(currentUser.getEmail()), anyList()))
                .thenReturn(loginResponseDto);
        when(authMapper.toAuthResultDto(anyString(), anyString(), any(LoginResponseDto.class)))
                .thenReturn(AuthResultDto.builder()
                        .accessToken("access-token-123")
                        .refreshToken("refresh-token-456")
                        .loginResponse(loginResponseDto)
                        .build());

        AuthResultDto result = oAuth2AccountService.linkAccountWithPassword(token, "password123");

        assertThat(result).isNotNull();
        assertThat(result.getAccessToken()).isEqualTo("access-token-123");

        ArgumentCaptor<UserOAuthAccount> captor = ArgumentCaptor.forClass(UserOAuthAccount.class);
        verify(userOAuthAccountRepo).save(captor.capture());
        UserOAuthAccount saved = captor.getValue();
        assertThat(saved.getUser()).isEqualTo(currentUser);
        assertThat(saved.getProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(saved.getProviderUserId()).isEqualTo("google-sub-explicit");
        assertThat(saved.getEmail()).isEqualTo("user@example.com");
    }

    @Test
    @DisplayName("Rule D: Email matching in linkAccountWithPassword trims whitespace and matches case-insensitively using Locale.ROOT")
    void shouldMatchEmailsCaseInsensitivelyWithWhitespaceInLinkAccountWithPassword() throws Exception {
        currentUser.setEmail("  User@Example.COM  ");
        String token = "link-token-case";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-case")
                .email("  user@example.com  ")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-case"))
                .thenReturn(Optional.empty());

        when(jwtService.generateTokenFromHotdropId(currentUser.getHotdropId())).thenReturn("access-token-123");
        RefreshToken refreshToken = RefreshToken.builder().token("refresh-token-456").build();
        when(refreshTokenService.createRefreshToken(currentUser.getHotdropId())).thenReturn(refreshToken);
        when(authMapper.toLoginResponseDto(any(), any(), any())).thenReturn(new LoginResponseDto());
        when(authMapper.toAuthResultDto(any(), any(), any())).thenReturn(AuthResultDto.builder().build());

        AuthResultDto result = oAuth2AccountService.linkAccountWithPassword(token, "password123");
        assertThat(result).isNotNull();

        ArgumentCaptor<UserOAuthAccount> captor = ArgumentCaptor.forClass(UserOAuthAccount.class);
        verify(userOAuthAccountRepo).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("user@example.com");
    }

    @Test
    @DisplayName("Rule D: Reject linkAccountWithPassword when Google email does not match HotDrop registered email")
    void shouldRejectLinkAccountWithPasswordWhenEmailMismatches() throws Exception {
        String token = "link-token-mismatch";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-mismatch")
                .email("intruder@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> oAuth2AccountService.linkAccountWithPassword(token, "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Both email addresses must match to link accounts");

        verify(userOAuthAccountRepo, never()).save(any());
    }

    // =========================================================================
    // Rule E: Ownership protection - Never transfer or overwrite provider identity
    // =========================================================================

    @Test
    @DisplayName("Rule E: Reject linkAccountWithPassword when Google identity is already linked to another HotDrop user")
    void shouldRejectLinkAccountWithPasswordWhenGoogleIdentityBelongsToAnotherUser() throws Exception {
        String token = "link-token-conflict";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-owned-by-other")
                .email("user@example.com")
                .build();

        UserOAuthAccount otherUserAccount = UserOAuthAccount.builder()
                .id(UUID.randomUUID())
                .user(otherUser)
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-owned-by-other")
                .email("other@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-owned-by-other"))
                .thenReturn(Optional.of(otherUserAccount));

        assertThatThrownBy(() -> oAuth2AccountService.linkAccountWithPassword(token, "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already linked to another HotDrop user");

        // Identity not transferred or modified
        assertThat(otherUserAccount.getUser()).isEqualTo(otherUser);
        verify(userOAuthAccountRepo, never()).save(any());
        verify(userOAuthAccountRepo, never()).delete(any());
    }

    @Test
    @DisplayName("Rule E: linkAccountWithPassword handles already linked to current user idempotently")
    void shouldHandleAlreadyLinkedToCurrentUserIdempotentlyInLinkAccountWithPassword() throws Exception {
        String token = "link-token-idempotent";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-same")
                .email("user@example.com")
                .build();

        UserOAuthAccount existingAccount = UserOAuthAccount.builder()
                .id(UUID.randomUUID())
                .user(currentUser)
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-same")
                .email("user@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.of(existingAccount));
        when(userOAuthAccountRepo.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-same"))
                .thenReturn(Optional.of(existingAccount));

        when(jwtService.generateTokenFromHotdropId(currentUser.getHotdropId())).thenReturn("access-token-123");
        RefreshToken refreshToken = RefreshToken.builder().token("refresh-token-456").build();
        when(refreshTokenService.createRefreshToken(currentUser.getHotdropId())).thenReturn(refreshToken);
        when(authMapper.toLoginResponseDto(any(), any(), any())).thenReturn(new LoginResponseDto());
        when(authMapper.toAuthResultDto(any(), any(), any())).thenReturn(AuthResultDto.builder().build());

        AuthResultDto result = oAuth2AccountService.linkAccountWithPassword(token, "password123");

        assertThat(result).isNotNull();
        // Idempotent: does NOT insert duplicate record
        verify(userOAuthAccountRepo, never()).save(any());
    }

    @Test
    @DisplayName("Rule E: Reject linkAccountWithPassword when user already has a different Google account linked")
    void shouldRejectLinkAccountWithPasswordWhenUserAlreadyHasDifferentGoogleAccount() throws Exception {
        String token = "link-token-diff";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-2")
                .email("user@example.com")
                .build();

        UserOAuthAccount existingAccount = UserOAuthAccount.builder()
                .id(UUID.randomUUID())
                .user(currentUser)
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-1")
                .email("user@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("password123", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.of(existingAccount));

        assertThatThrownBy(() -> oAuth2AccountService.linkAccountWithPassword(token, "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already have a GOOGLE account linked");

        verify(userOAuthAccountRepo, never()).save(any());
    }

    @Test
    @DisplayName("Security: Reject linkAccountWithPassword when password is invalid")
    void shouldRejectLinkAccountWithPasswordWhenPasswordIsInvalid() throws Exception {
        String token = "link-token-badpwd";
        OAuthLinkData linkData = OAuthLinkData.builder()
                .userId(currentUser.getId())
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-badpwd")
                .email("user@example.com")
                .build();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(OAuth2AccountServiceImpl.LINK_TOKEN_PREFIX + token))
                .thenReturn(objectMapper.writeValueAsString(linkData));

        when(userRepo.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("wrongpassword", currentUser.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> oAuth2AccountService.linkAccountWithPassword(token, "wrongpassword"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Invalid password");

        verify(userOAuthAccountRepo, never()).save(any());
    }

    // =========================================================================
    // Rule B: Logged-in users may unlink Google
    // =========================================================================

    @Test
    @DisplayName("Rule B: Logged-in user with valid password unlinks Google successfully")
    void shouldSuccessfullyUnlinkGoogleAccountWhenPasswordExists() {
        UserOAuthAccount linkedAccount = UserOAuthAccount.builder()
                .id(UUID.randomUUID())
                .user(currentUser)
                .provider(AuthProvider.GOOGLE)
                .providerUserId("google-sub-unlink")
                .email("user@example.com")
                .build();

        when(userRepo.findByHotdropId(currentUser.getHotdropId())).thenReturn(Optional.of(currentUser));
        when(userOAuthAccountRepo.countByUserId(currentUser.getId())).thenReturn(1L);
        when(passwordEncoder.matches("mypassword", currentUser.getPassword())).thenReturn(true);
        when(userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), AuthProvider.GOOGLE))
                .thenReturn(Optional.of(linkedAccount));

        oAuth2AccountService.unlinkAccount(currentUser.getHotdropId(), AuthProvider.GOOGLE, "mypassword");

        verify(userOAuthAccountRepo).delete(linkedAccount);
        verify(userOAuthAccountRepo).flush();
    }

    @Test
    @DisplayName("Rule B: Reject unlinking when password is invalid")
    void shouldRejectUnlinkingGoogleWhenPasswordIsInvalid() {
        when(userRepo.findByHotdropId(currentUser.getHotdropId())).thenReturn(Optional.of(currentUser));
        when(userOAuthAccountRepo.countByUserId(currentUser.getId())).thenReturn(1L);
        when(passwordEncoder.matches("wrongpassword", currentUser.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> oAuth2AccountService.unlinkAccount(currentUser.getHotdropId(), AuthProvider.GOOGLE, "wrongpassword"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Invalid password");

        verify(userOAuthAccountRepo, never()).delete(any());
        verify(userOAuthAccountRepo, never()).flush();
    }

    @Test
    @DisplayName("Rule B: Reject unlinking when password is empty or null")
    void shouldRejectUnlinkingGoogleWhenPasswordIsEmpty() {
        when(userRepo.findByHotdropId(currentUser.getHotdropId())).thenReturn(Optional.of(currentUser));
        when(userOAuthAccountRepo.countByUserId(currentUser.getId())).thenReturn(1L);

        assertThatThrownBy(() -> oAuth2AccountService.unlinkAccount(currentUser.getHotdropId(), AuthProvider.GOOGLE, ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Password is required to disconnect GOOGLE");

        verify(userOAuthAccountRepo, never()).delete(any());
        verify(userOAuthAccountRepo, never()).flush();
    }

    @Test
    @DisplayName("Rule B: Reject unlinking Google when it is the user's only login method (lockout guard)")
    void shouldRejectUnlinkingGoogleWhenItIsSoleAuthMethod() {
        currentUser.setPassword(null); // No password set

        when(userRepo.findByHotdropId(currentUser.getHotdropId())).thenReturn(Optional.of(currentUser));
        when(userOAuthAccountRepo.countByUserId(currentUser.getId())).thenReturn(1L);

        assertThatThrownBy(() -> oAuth2AccountService.unlinkAccount(currentUser.getHotdropId(), AuthProvider.GOOGLE, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot disconnect your only login method");

        verify(userOAuthAccountRepo, never()).delete(any());
        verify(userOAuthAccountRepo, never()).flush();
    }

    // =========================================================================
    // Handlers & Failure UX
    // =========================================================================

    @Test
    @DisplayName("UX: OAuth2AuthenticationFailureHandler extracts clean error description")
    void shouldRedirectWithErrorDescriptionOnFailure() throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthenticationException exception = new OAuth2AuthenticationException(
                new org.springframework.security.oauth2.core.OAuth2Error("email_mismatch",
                        "Google email (foo@gmail.com) does not match your HotDrop registered email (user@example.com). Both email addresses must match to link accounts.",
                        null),
                "Google email does not match"
        );

        failureHandler.onAuthenticationFailure(request, response, exception);

        assertThat(response.getRedirectedUrl())
                .contains("http://localhost:5173/oauth2/redirect")
                .contains("error=Google email (foo@gmail.com) does not match your HotDrop registered email (user@example.com). Both email addresses must match to link accounts.");
    }

    @Test
    @DisplayName("UX: GlobalExceptionHandler returns HTTP 409 Conflict for DataIntegrityViolationException")
    void shouldReturnHttp409ForDataIntegrityViolation() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/test/integrity");

        DataIntegrityViolationException ex = new DataIntegrityViolationException("duplicate key value violates unique constraint uk_oauth_provider_user");

        ResponseEntity<ApiErrorResponseDto> response = globalExceptionHandler.handleDataIntegrityViolation(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(409);
        assertThat(response.getBody().getMessage()).contains("A conflict occurred due to existing data or concurrent operation");
    }
}

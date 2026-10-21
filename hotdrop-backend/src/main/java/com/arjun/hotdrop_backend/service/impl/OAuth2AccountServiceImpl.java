package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.dto.AuthResultDto;
import com.arjun.hotdrop_backend.dto.LinkedAccountsSummaryDto;
import com.arjun.hotdrop_backend.dto.LoginResponseDto;
import com.arjun.hotdrop_backend.dto.OAuthAccountResponseDto;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.Role;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.entity.UserOAuthAccount;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.mapper.AuthMapper;
import com.arjun.hotdrop_backend.repository.RoleRepo;
import com.arjun.hotdrop_backend.repository.UserOAuthAccountRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.security.oauth2.CustomOAuth2User;
import com.arjun.hotdrop_backend.security.oauth2.OAuthLinkData;
import com.arjun.hotdrop_backend.security.oauth2.user.OAuth2UserInfo;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.OAuth2AccountService;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OAuth2AccountServiceImpl implements OAuth2AccountService {

    public static final String LINK_INTENT_PREFIX = "oauth2:link_intent:";
    public static final String LINK_UNAUTHORIZED_PREFIX = "oauth2:link_unauth:";

    public static final String EXCHANGE_CODE_PREFIX = "oauth2:code:";
    private static final Duration EXCHANGE_CODE_TTL = Duration.ofSeconds(60);

    public static final String LINK_TOKEN_PREFIX = "oauth2:link:";
    private static final Duration LINK_TOKEN_TTL = Duration.ofMinutes(5);

    private final UserOAuthAccountRepo userOAuthAccountRepo;
    private final UserRepo userRepo;
    private final RoleRepo roleRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final AuthMapper authMapper;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public CustomOAuth2User processOAuth2User(OAuth2UserInfo userInfo, AuthProvider provider) {
        return processOAuth2User(userInfo, provider, null);
    }

    @Override
    @Transactional
    public CustomOAuth2User processOAuth2User(OAuth2UserInfo userInfo, AuthProvider provider, UUID linkingUserId) {
        if (linkingUserId != null) {
            log.warn("Account linking rejected: logged-in user {} attempted to link account.", linkingUserId);
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("linking_prohibited",
                            "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page.",
                            null),
                    "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page."
            );
        }
        return processStandardOAuthUser(userInfo, provider);
    }

    private CustomOAuth2User processAccountLinking(OAuth2UserInfo userInfo, AuthProvider provider, UUID linkingUserId) {
        User currentUser = userRepo.findById(linkingUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (currentUser.isBanned()) {
            log.warn("Account link rejected: user {} is banned.", currentUser.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        // Scenario 4: Google email is not verified
        if (!userInfo.isEmailVerified()) {
            log.warn("Account link rejected for user {}: Google email is unverified.", currentUser.getHotdropId());
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("unverified_google_email",
                            "Your Google email is not verified. Please verify your email with Google.",
                            null),
                    "Your Google email is not verified. Please verify your email with Google."
            );
        }

        String hotdropEmail = currentUser.getEmail() != null ? currentUser.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String googleEmail = userInfo.getEmail() != null ? userInfo.getEmail().trim().toLowerCase(Locale.ROOT) : "";

        // Scenario 2: Emails do not match
        if (hotdropEmail.isBlank() || googleEmail.isBlank() || !hotdropEmail.equals(googleEmail)) {
            log.warn("Account link rejected for user {}: email mismatch (HotDrop: {}, Google: {})",
                    currentUser.getHotdropId(),
                    MaskUtils.maskEmail(hotdropEmail),
                    MaskUtils.maskEmail(googleEmail));
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("email_mismatch",
                            "You can only link a Google account with the same email address as your HotDrop account. Both email addresses must match to link accounts.",
                            null),
                    "Google email (" + googleEmail + ") does not match your HotDrop registered email (" + hotdropEmail + "). Both email addresses must match to link accounts."
            );
        }

        String providerUserId = userInfo.getId();

        // Scenario 3 & 5: Check whether Google provider subject ID is already linked
        Optional<UserOAuthAccount> existingAccountOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(provider, providerUserId);
        if (existingAccountOpt.isPresent()) {
            UserOAuthAccount existingAccount = existingAccountOpt.get();
            User linkedUser = existingAccount.getUser();

            if (linkedUser.getId().equals(currentUser.getId())) {
                log.info("Google identity {} is already linked to current user {}. Graceful idempotent completion.",
                        providerUserId, currentUser.getHotdropId());
                return CustomOAuth2User.linkSuccess(userInfo, currentUser);
            } else {
                log.warn("Account link rejected: Google identity {} is already linked to another user: {}. Rejecting link for user {}.",
                        providerUserId, linkedUser.getHotdropId(), currentUser.getHotdropId());
                throw new OAuth2AuthenticationException(
                        new OAuth2Error("account_conflict",
                                "This " + provider.name() + " account is already linked to another HotDrop account.",
                                null),
                        "This " + provider.name() + " account is already linked to another HotDrop account."
                );
            }
        }

        // Check if current user already has this provider linked with a different providerUserId
        Optional<UserOAuthAccount> userExistingProviderOpt = userOAuthAccountRepo.findByUserIdAndProvider(currentUser.getId(), provider);
        if (userExistingProviderOpt.isPresent()) {
            UserOAuthAccount userExistingAccount = userExistingProviderOpt.get();
            if (userExistingAccount.getProviderUserId().equals(providerUserId)) {
                return CustomOAuth2User.linkSuccess(userInfo, currentUser);
            } else {
                log.warn("User {} already has a different {} account linked ({})",
                        currentUser.getHotdropId(), provider, userExistingAccount.getProviderUserId());
                throw new OAuth2AuthenticationException(
                        new OAuth2Error("account_conflict",
                                "You already have a " + provider.name() + " account linked to this profile.",
                                null),
                        "You already have a " + provider.name() + " account linked to this profile."
                );
            }
        }

        // Scenario 1: Emails match & identity unclaimed -> Persist association
        UserOAuthAccount newAccount = UserOAuthAccount.builder()
                .user(currentUser)
                .provider(provider)
                .providerUserId(providerUserId)
                .email(googleEmail)
                .build();

        try {
            userOAuthAccountRepo.save(newAccount);
            log.info("Successfully linked {} identity {} to user {}", provider, providerUserId, currentUser.getHotdropId());
            return CustomOAuth2User.linkSuccess(userInfo, currentUser);
        } catch (DataIntegrityViolationException e) {
            log.warn("Concurrent link race detected for provider {} providerUserId {}. Resolving race condition.",
                    provider, providerUserId);
            Optional<UserOAuthAccount> resolvedOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(provider, providerUserId);
            if (resolvedOpt.isPresent()) {
                User resolvedUser = resolvedOpt.get().getUser();
                if (resolvedUser.getId().equals(currentUser.getId())) {
                    log.info("Concurrent link race resolved: current user {} successfully owns the link", currentUser.getHotdropId());
                    return CustomOAuth2User.linkSuccess(userInfo, currentUser);
                } else {
                    log.warn("Concurrent link race resolved: another user {} won the race for providerUserId {}",
                            resolvedUser.getHotdropId(), providerUserId);
                    throw new OAuth2AuthenticationException(
                            new OAuth2Error("account_conflict",
                                    "This " + provider.name() + " account is already linked to another HotDrop account.",
                                    null),
                            "This " + provider.name() + " account is already linked to another HotDrop account."
                    );
                }
            }
            throw e;
        }
    }

    private CustomOAuth2User processStandardOAuthUser(OAuth2UserInfo userInfo, AuthProvider provider) {
        String providerUserId = userInfo.getId();
        String email = userInfo.getEmail() != null ? userInfo.getEmail().trim().toLowerCase(Locale.ROOT) : null;

        log.info("Processing OAuth2 user from provider: {}, providerUserId: {}, email: {}",
                provider, providerUserId, email != null ? MaskUtils.maskEmail(email) : "null");

        // Rule D: Reject unverified or missing Google emails
        if (provider == AuthProvider.GOOGLE && (!userInfo.isEmailVerified() || email == null || email.isBlank())) {
            log.warn("OAuth2 rejected for provider {}: Google email is unverified or missing.", provider);
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("unverified_google_email",
                            "Your Google email is not verified. Please verify your email with Google.",
                            null),
                    "Your Google email is not verified. Please verify your email with Google."
            );
        }

        // Rule D: Reject unverified or missing GitHub emails
        if (provider == AuthProvider.GITHUB && (!userInfo.isEmailVerified() || email == null || email.isBlank())) {
            log.warn("OAuth2 rejected for provider {}: GitHub email is unverified or missing.", provider);
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("unverified_github_email",
                            "Your GitHub email is not verified. Please verify your email with GitHub.",
                            null),
                    "Your GitHub email is not verified. Please verify your email with GitHub."
            );
        }

        // Case A: UserOAuthAccount exists for (provider, providerUserId)
        Optional<UserOAuthAccount> oauthAccountOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(provider, providerUserId);
        if (oauthAccountOpt.isPresent()) {
            User existingUser = oauthAccountOpt.get().getUser();
            if (existingUser.isBanned()) {
                log.warn("Blocked login attempt for banned user: {}", existingUser.getHotdropId());
                throw new IllegalStateException("Your account has been banned.");
            }

            // Sync profile picture if currently missing
            if ((existingUser.getProfileImageUrl() == null || existingUser.getProfileImageUrl().isBlank())
                    && userInfo.getImageUrl() != null && !userInfo.getImageUrl().isBlank()) {
                existingUser.setProfileImageUrl(userInfo.getImageUrl());
                userRepo.save(existingUser);
            }

            log.info("Case A: OAuth account matched existing link for user: {}", existingUser.getHotdropId());
            return CustomOAuth2User.authenticated(userInfo, existingUser);
        }

        // Case B: Existing HotDrop account with matching email
        if (email != null) {
            Optional<User> existingUserOpt = userRepo.findByEmail(email);
            if (existingUserOpt.isPresent()) {
                User existingUser = existingUserOpt.get();
                if (existingUser.isBanned()) {
                    log.warn("Blocked link attempt for banned user: {}", existingUser.getHotdropId());
                    throw new IllegalStateException("Your account has been banned.");
                }

                log.info("Case B: Existing user with email {} found. Requiring account linking.", MaskUtils.maskEmail(email));
                return CustomOAuth2User.linkRequired(userInfo, existingUser);
            }
        }

        // Case C: Auto-provision new User
        log.info("Case C: No account found for email {}. Auto-provisioning new user.", email != null ? MaskUtils.maskEmail(email) : "unknown");
        Role userRole = roleRepo.findByRoleName(RoleType.USER)
                .orElseThrow(() -> new ResourceNotFoundException("Default role 'USER' not found."));

        String hotdropId = generateUniqueHotdropId(userInfo);
        String[] nameParts = parseName(userInfo.getName(), hotdropId);

        User newUser = User.builder()
                .hotdropId(hotdropId)
                .email(email)
                .firstName(nameParts[0])
                .lastName(nameParts[1])
                .password(null)
                .emailVerified(true)
                .authProvider(provider)
                .profileImageUrl(userInfo.getImageUrl())
                .roles(Set.of(userRole))
                .build();

        User savedUser;
        try {
            savedUser = userRepo.save(newUser);
        } catch (DataIntegrityViolationException e) {
            log.warn("Concurrent user creation race detected for email {}. Re-fetching resolved user.",
                    email != null ? MaskUtils.maskEmail(email) : "unknown");
            if (email != null) {
                Optional<User> existingUserOpt = userRepo.findByEmail(email);
                if (existingUserOpt.isPresent()) {
                    return CustomOAuth2User.linkRequired(userInfo, existingUserOpt.get());
                }
            }
            Optional<UserOAuthAccount> existingAccountOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(provider, providerUserId);
            if (existingAccountOpt.isPresent()) {
                return CustomOAuth2User.authenticated(userInfo, existingAccountOpt.get().getUser());
            }
            throw e;
        }

        UserOAuthAccount newOAuthAccount = UserOAuthAccount.builder()
                .user(savedUser)
                .provider(provider)
                .providerUserId(providerUserId)
                .email(email)
                .build();

        try {
            userOAuthAccountRepo.save(newOAuthAccount);
        } catch (DataIntegrityViolationException e) {
            log.warn("Concurrent OAuth signup race detected for provider: {}, providerUserId: {}. Re-fetching resolved account.",
                    provider, providerUserId);
            Optional<UserOAuthAccount> resolvedOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(provider, providerUserId);
            if (resolvedOpt.isPresent()) {
                User resolvedUser = resolvedOpt.get().getUser();
                return CustomOAuth2User.authenticated(userInfo, resolvedUser);
            }
            throw e;
        }

        log.info("Provisioned new user {} with {} OAuth account", savedUser.getHotdropId(), provider);
        return CustomOAuth2User.authenticated(userInfo, savedUser);
    }

    @Override
    public UUID resolveLinkingUserId(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }

        if (redisTemplate != null) {
            String unauthKey = LINK_UNAUTHORIZED_PREFIX + state;
            String isUnauth = redisTemplate.opsForValue().getAndDelete(unauthKey);

            String intentKey = LINK_INTENT_PREFIX + state;
            String userIdStr = redisTemplate.opsForValue().getAndDelete(intentKey);

            if ("true".equalsIgnoreCase(isUnauth) || (userIdStr != null && !userIdStr.isBlank())) {
                log.warn("OAuth linking intent rejected for state {}: logged-in linking is prohibited.", state);
                throw new OAuth2AuthenticationException(
                        new OAuth2Error("linking_prohibited",
                                "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page.",
                                null),
                        "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page."
                );
            }
        }

        return null;
    }

    @Override
    public String createExchangeCode(UUID userId) {
        String code = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(EXCHANGE_CODE_PREFIX + code, userId.toString(), EXCHANGE_CODE_TTL);
        log.debug("Created OAuth exchange code for user {}", userId);
        return code;
    }

    @Override
    public String createLinkToken(OAuthLinkData linkData) {
        String token = UUID.randomUUID().toString();
        try {
            String json = objectMapper.writeValueAsString(linkData);
            redisTemplate.opsForValue().set(LINK_TOKEN_PREFIX + token, json, LINK_TOKEN_TTL);
            log.debug("Created OAuth link token for user {}", linkData.getUserId());
            return token;
        } catch (Exception e) {
            log.error("Failed to serialize OAuth link data", e);
            throw new RuntimeException("Could not initiate account linking", e);
        }
    }

    @Override
    @Transactional
    public AuthResultDto exchangeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Authorization exchange code is required.");
        }

        String key = EXCHANGE_CODE_PREFIX + code;
        String userIdStr = redisTemplate.opsForValue().getAndDelete(key);
        if (userIdStr == null) {
            log.warn("OAuth exchange failed: code expired or invalid.");
            throw new IllegalArgumentException("Invalid or expired authorization code.");
        }

        UUID userId = UUID.fromString(userIdStr);
        User user = userRepo.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (user.isBanned()) {
            log.warn("Login blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepo.save(user);

        String accessToken = jwtService.generateTokenFromHotdropId(user.getHotdropId());
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user.getHotdropId());

        List<String> roles = user.getRoles().stream()
                .map(role -> role.getRoleName().name())
                .toList();

        LoginResponseDto loginResponse = authMapper.toLoginResponseDto(user.getHotdropId(), user.getEmail(), roles);
        loginResponse.setId(user.getId());
        log.info("OAuth exchange completed successfully for user: {}", user.getHotdropId());

        return authMapper.toAuthResultDto(accessToken, refreshToken.getToken(), loginResponse);
    }

    @Override
    @Transactional
    public AuthResultDto linkAccountWithPassword(String token, String password) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Link token is required.");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password is required.");
        }

        String key = LINK_TOKEN_PREFIX + token;
        String json = redisTemplate.opsForValue().getAndDelete(key);
        if (json == null) {
            log.warn("OAuth link failed: token expired or invalid.");
            throw new IllegalArgumentException("Invalid or expired linking token. Please try signing in again.");
        }

        OAuthLinkData linkData;
        try {
            linkData = objectMapper.readValue(json, OAuthLinkData.class);
        } catch (Exception e) {
            log.error("Failed to deserialize link token data", e);
            throw new IllegalArgumentException("Corrupted link token session.");
        }

        User user = userRepo.findById(linkData.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (user.isBanned()) {
            log.warn("Link blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        if (user.getPassword() == null || user.getPassword().isBlank()) {
            log.warn("Link blocked: user {} has no password set.", user.getHotdropId());
            throw new IllegalStateException("This account does not have a password set. Please log in with your primary social account.");
        }

        if (!passwordEncoder.matches(password, user.getPassword())) {
            log.warn("Account link failed: invalid password for user {}", user.getHotdropId());
            throw new BadCredentialsException("Invalid password. Linking failed.");
        }

        // Rule D: Strict email matching
        String hotdropEmail = user.getEmail() != null ? user.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String providerEmail = linkData.getEmail() != null ? linkData.getEmail().trim().toLowerCase(Locale.ROOT) : "";

        if (hotdropEmail.isBlank() || providerEmail.isBlank() || !hotdropEmail.equals(providerEmail)) {
            log.warn("Account link rejected for user {}: email mismatch (HotDrop: {}, Provider: {})",
                    user.getHotdropId(),
                    MaskUtils.maskEmail(hotdropEmail),
                    MaskUtils.maskEmail(providerEmail));
            throw new IllegalStateException(linkData.getProvider().name() + " email (" + providerEmail + ") does not match your HotDrop registered email (" + hotdropEmail + "). Both email addresses must match to link accounts.");
        }

        // Check if current user already has this provider linked with a different providerUserId
        Optional<UserOAuthAccount> userExistingProviderOpt = userOAuthAccountRepo.findByUserIdAndProvider(user.getId(), linkData.getProvider());
        if (userExistingProviderOpt.isPresent()) {
            UserOAuthAccount userExistingAccount = userExistingProviderOpt.get();
            if (!userExistingAccount.getProviderUserId().equals(linkData.getProviderUserId())) {
                log.warn("User {} already has a different {} account linked ({})",
                        user.getHotdropId(), linkData.getProvider(), userExistingAccount.getProviderUserId());
                throw new IllegalStateException("You already have a " + linkData.getProvider().name() + " account linked to this profile.");
            }
        }

        // Rule E: Ownership protection - check whether provider account belongs to another user
        Optional<UserOAuthAccount> existingLinkOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(linkData.getProvider(), linkData.getProviderUserId());
        if (existingLinkOpt.isPresent()) {
            User linkedUser = existingLinkOpt.get().getUser();
            if (!linkedUser.getId().equals(user.getId())) {
                log.warn("Account link rejected: provider account {} ({}) already linked to user {}",
                        linkData.getProvider(), linkData.getProviderUserId(), linkedUser.getHotdropId());
                throw new IllegalStateException("This " + linkData.getProvider() + " account is already linked to another HotDrop user.");
            }
            log.info("{} identity {} is already linked to user {}. Idempotent completion.",
                    linkData.getProvider(), linkData.getProviderUserId(), user.getHotdropId());
        } else {
            UserOAuthAccount account = UserOAuthAccount.builder()
                    .user(user)
                    .provider(linkData.getProvider())
                    .providerUserId(linkData.getProviderUserId())
                    .email(providerEmail)
                    .build();
            try {
                userOAuthAccountRepo.save(account);
                log.info("Successfully linked provider {} to user {}", linkData.getProvider(), user.getHotdropId());
            } catch (DataIntegrityViolationException e) {
                log.warn("Concurrent link race detected for provider {} and user {}", linkData.getProvider(), user.getHotdropId());
                Optional<UserOAuthAccount> resolvedOpt = userOAuthAccountRepo.findByProviderAndProviderUserId(linkData.getProvider(), linkData.getProviderUserId());
                if (resolvedOpt.isPresent() && !resolvedOpt.get().getUser().getId().equals(user.getId())) {
                    throw new IllegalStateException("This " + linkData.getProvider() + " account is already linked to another HotDrop user.");
                }
            }
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepo.save(user);

        String accessToken = jwtService.generateTokenFromHotdropId(user.getHotdropId());
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user.getHotdropId());

        List<String> roles = user.getRoles().stream()
                .map(role -> role.getRoleName().name())
                .toList();

        LoginResponseDto loginResponse = authMapper.toLoginResponseDto(user.getHotdropId(), user.getEmail(), roles);
        return authMapper.toAuthResultDto(accessToken, refreshToken.getToken(), loginResponse);
    }

    @Override
    @Transactional
    public void unlinkAccount(String hotdropId, AuthProvider provider, String password) {
        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        boolean hasPassword = user.getPassword() != null && !user.getPassword().isBlank();
        long oauthCount = userOAuthAccountRepo.countByUserId(user.getId());

        if (!hasPassword && oauthCount <= 1) {
            log.warn("Unlink rejected for user {}: cannot disconnect only authentication method", user.getHotdropId());
            throw new IllegalStateException("Cannot disconnect your only login method. Please set a password or connect another login method before unlinking " + provider.name() + ".");
        }

        if (hasPassword) {
            if (password == null || password.isBlank()) {
                log.warn("Unlink rejected for user {}: password is required to unlink provider {}", user.getHotdropId(), provider);
                throw new IllegalArgumentException("Password is required to disconnect " + provider.name() + ".");
            }

            if (!passwordEncoder.matches(password, user.getPassword())) {
                log.warn("Unlink rejected for user {}: invalid password for disconnecting provider {}", user.getHotdropId(), provider);
                throw new BadCredentialsException("Invalid password. Disconnection failed.");
            }
        }

        UserOAuthAccount account = userOAuthAccountRepo.findByUserIdAndProvider(user.getId(), provider)
                .orElseThrow(() -> new ResourceNotFoundException("No linked account found for provider " + provider));

        userOAuthAccountRepo.delete(account);
        userOAuthAccountRepo.flush();
        log.info("Unlinked provider {} for user {}", provider, user.getHotdropId());
    }

    @Override
    @Transactional
    public void unlinkAccount(String hotdropId, AuthProvider provider) {
        unlinkAccount(hotdropId, provider, null);
    }

    @Override
    @Transactional(readOnly = true)
    public LinkedAccountsSummaryDto getLinkedAccountsSummary(String hotdropId) {
        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        boolean hasPassword = user.getPassword() != null && !user.getPassword().isBlank();
        List<UserOAuthAccount> accounts = userOAuthAccountRepo.findByUserId(user.getId());

        List<OAuthAccountResponseDto> dtos = accounts.stream()
                .map(a -> OAuthAccountResponseDto.builder()
                        .provider(a.getProvider())
                        .providerUserId(a.getProviderUserId())
                        .email(a.getEmail())
                        .linkedAt(a.getCreatedAt())
                        .build())
                .toList();

        return LinkedAccountsSummaryDto.builder()
                .hotdropId(user.getHotdropId())
                .email(user.getEmail())
                .hasPassword(hasPassword)
                .linkedAccounts(dtos)
                .build();
    }

    private String generateUniqueHotdropId(OAuth2UserInfo userInfo) {
        String candidate = null;
        if (userInfo.getAttributes().containsKey("login")) {
            candidate = String.valueOf(userInfo.getAttributes().get("login")).trim().toLowerCase(Locale.ROOT);
        }

        if (candidate == null || candidate.isBlank()) {
            String email = userInfo.getEmail();
            if (email != null && email.contains("@")) {
                candidate = email.substring(0, email.indexOf('@')).trim().toLowerCase(Locale.ROOT);
            } else if (userInfo.getName() != null && !userInfo.getName().isBlank()) {
                candidate = userInfo.getName().trim().toLowerCase(Locale.ROOT);
            } else {
                candidate = "user";
            }
        }

        candidate = candidate.replaceAll("[^a-z0-9_]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");

        if (candidate.length() < 3) {
            candidate = "user_" + candidate;
        }
        if (candidate.length() > 20) {
            candidate = candidate.substring(0, 20);
        }

        String base = candidate;
        int counter = 1;
        while (userRepo.existsByHotdropId(candidate)) {
            candidate = base + counter;
            counter++;
        }

        return candidate;
    }

    private String[] parseName(String fullName, String fallback) {
        if (fullName == null || fullName.isBlank()) {
            return new String[]{fallback, ""};
        }
        String trimmed = fullName.trim();
        int spaceIndex = trimmed.indexOf(' ');
        if (spaceIndex == -1) {
            String first = trimmed.length() > 50 ? trimmed.substring(0, 50) : trimmed;
            return new String[]{first, ""};
        }
        String first = trimmed.substring(0, spaceIndex).trim();
        String last = trimmed.substring(spaceIndex + 1).trim();
        if (first.length() > 50) first = first.substring(0, 50);
        if (last.length() > 50) last = last.substring(0, 50);
        return new String[]{first, last};
    }
}

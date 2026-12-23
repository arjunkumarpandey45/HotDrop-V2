package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.repository.RefreshTokenRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.RefreshTokenService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {
    @Value("${app.jwt.refresh-expiration-ms}")
    private Long refreshExpirationMs;

    private final RefreshTokenRepo refreshTokenRepo;
    private final UserRepo userRepo;

    @Override
    @Transactional
    public RefreshToken createRefreshToken(String hotdropId) {
        log.info("Creating refresh token for user: {}", MaskUtils.maskIdentifier(hotdropId));
        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> {
                    log.warn("Cannot create refresh token: user not found for {}", MaskUtils.maskIdentifier(hotdropId));
                    return new ResourceNotFoundException("User not found with id: " + hotdropId);
                });

        return createTokenForUser(user, UUID.randomUUID());
    }

    private RefreshToken createTokenForUser(User user, UUID familyId) {
        String rawToken = TokenHashUtils.generateSecureToken();
        String tokenHash = TokenHashUtils.sha256Hex(rawToken);

        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(tokenHash)
                .familyId(familyId != null ? familyId : UUID.randomUUID())
                .expiryDate(Instant.now().plusMillis(refreshExpirationMs))
                .revoked(false)
                .createdAt(Instant.now())
                .token(rawToken)
                .build();

        RefreshToken savedToken = refreshTokenRepo.save(refreshToken);
        savedToken.setToken(rawToken);
        log.info("Created refresh token for user: {}", MaskUtils.maskIdentifier(user.getHotdropId()));
        return savedToken;
    }

    @Override
    @Transactional(noRollbackFor = {BadCredentialsException.class, AccountBannedException.class})
    public RefreshToken verifyAndRotate(String tokenString) {
        if (tokenString == null || tokenString.isBlank()) {
            throw new BadCredentialsException("Refresh token is missing.");
        }

        String tokenHash = TokenHashUtils.sha256Hex(tokenString);
        RefreshToken refreshToken = refreshTokenRepo.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Refresh token not found or invalid."));

        User user = refreshToken.getUser();
        if (user == null) {
            refreshTokenRepo.delete(refreshToken);
            throw new BadCredentialsException("Refresh token not found or invalid.");
        }

        if (user.isBanned()) {
            refreshTokenRepo.deleteByUser(user);
            log.warn("Refresh token blocked: user {} is banned.", MaskUtils.maskIdentifier(user.getHotdropId()));
            throw new AccountBannedException("Your account has been banned.");
        }

        if (refreshToken.isRevoked() || refreshToken.getUsedAt() != null) {
            log.warn("Refresh token reuse/revocation detected for user: {}, family: {}",
                    MaskUtils.maskIdentifier(user.getHotdropId()), refreshToken.getFamilyId());
            refreshTokenRepo.revokeFamily(refreshToken.getFamilyId());
            throw new BadCredentialsException("Refresh token reuse detected. Please login again.");
        }

        if (refreshToken.getExpiryDate().isBefore(Instant.now())) {
            refreshTokenRepo.delete(refreshToken);
            log.warn("Expired refresh token rejected for user: {}", MaskUtils.maskIdentifier(user.getHotdropId()));
            throw new BadCredentialsException("Refresh token has expired. Please login again.");
        }

        refreshToken.setUsedAt(Instant.now());
        refreshTokenRepo.save(refreshToken);

        return createTokenForUser(user, refreshToken.getFamilyId());
    }

    @Override
    @Transactional
    public void revokeByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String tokenHash = TokenHashUtils.sha256Hex(rawToken);
        refreshTokenRepo.findByTokenHash(tokenHash)
                .ifPresent(token -> {
                    refreshTokenRepo.deleteByFamilyId(token.getFamilyId());
                    log.info("Revoked refresh token family for user: {}",
                            token.getUser() != null ? MaskUtils.maskIdentifier(token.getUser().getHotdropId()) : "unknown");
                });
    }

    @Override
    @Transactional
    public void revokeAllForUser(User user) {
        if (user == null) {
            return;
        }
        int deleted = refreshTokenRepo.deleteByUser(user);
        log.info("Revoked {} refresh token(s) for user: {}", deleted, MaskUtils.maskIdentifier(user.getHotdropId()));
    }

    @Override
    public long getRefreshExpirationSeconds() {
        return refreshExpirationMs != null && refreshExpirationMs > 0
                ? Math.max(1L, refreshExpirationMs / 1000L)
                : 7L * 24 * 60 * 60;
    }
}

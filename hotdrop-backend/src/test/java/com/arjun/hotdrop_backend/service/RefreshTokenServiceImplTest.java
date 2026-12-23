package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.repository.RefreshTokenRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.impl.RefreshTokenServiceImpl;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    @Mock
    private RefreshTokenRepo refreshTokenRepo;

    @Mock
    private UserRepo userRepo;

    @InjectMocks
    private RefreshTokenServiceImpl refreshTokenService;

    private User sampleUser;
    private static final long REFRESH_EXPIRATION_MS = 604800000L; // 7 days

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(refreshTokenService, "refreshExpirationMs", REFRESH_EXPIRATION_MS);

        sampleUser = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("test_dev")
                .email("test@hotdrop.io")
                .build();
    }

    @Nested
    @DisplayName("Create Refresh Token Tests")
    class CreateRefreshTokenTests {

        @Test
        @DisplayName("Should create a cryptographically random refresh token and persist only its SHA-256 hash")
        void createRefreshToken_UserExists_Success() {
            when(userRepo.findByHotdropId("test_dev")).thenReturn(Optional.of(sampleUser));
            when(refreshTokenRepo.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

            RefreshToken result = refreshTokenService.createRefreshToken("test_dev");

            assertThat(result).isNotNull();
            assertThat(result.getUser()).isEqualTo(sampleUser);
            assertThat(result.getToken()).isNotBlank();
            assertThat(result.getTokenHash()).isEqualTo(TokenHashUtils.sha256Hex(result.getToken()));
            assertThat(result.getTokenHash()).isNotEqualTo(result.getToken());
            assertThat(result.getFamilyId()).isNotNull();
            assertThat(result.getExpiryDate()).isAfter(Instant.now());

            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepo).save(captor.capture());
            RefreshToken capturedToken = captor.getValue();
            assertThat(capturedToken.getUser()).isEqualTo(sampleUser);
            assertThat(capturedToken.getTokenHash()).isEqualTo(TokenHashUtils.sha256Hex(result.getToken()));
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when user does not exist")
        void createRefreshToken_UserNotFound_ThrowsException() {
            when(userRepo.findByHotdropId("unknown_user")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> refreshTokenService.createRefreshToken("unknown_user"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("User not found with id: unknown_user");

            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }
    }

    @Nested
    @DisplayName("Verify And Rotate Tests")
    class VerifyAndRotateTests {

        @Test
        @DisplayName("Should mark old token used, preserve familyId, and issue new hashed token")
        void verifyAndRotate_ValidToken_Success() {
            String oldRawToken = "old_valid_token";
            String oldHash = TokenHashUtils.sha256Hex(oldRawToken);
            UUID familyId = UUID.randomUUID();

            RefreshToken existingToken = RefreshToken.builder()
                    .id(UUID.randomUUID())
                    .tokenHash(oldHash)
                    .familyId(familyId)
                    .user(sampleUser)
                    .expiryDate(Instant.now().plusSeconds(3600))
                    .revoked(false)
                    .build();

            when(refreshTokenRepo.findByTokenHashForUpdate(oldHash)).thenReturn(Optional.of(existingToken));
            when(refreshTokenRepo.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

            RefreshToken rotatedToken = refreshTokenService.verifyAndRotate(oldRawToken);

            assertThat(rotatedToken).isNotNull();
            assertThat(rotatedToken.getToken()).isNotBlank().isNotEqualTo(oldRawToken);
            assertThat(rotatedToken.getTokenHash()).isEqualTo(TokenHashUtils.sha256Hex(rotatedToken.getToken()));
            assertThat(rotatedToken.getFamilyId()).isEqualTo(familyId);
            assertThat(rotatedToken.getUser()).isEqualTo(sampleUser);
            assertThat(existingToken.getUsedAt()).isNotNull();

            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepo, times(2)).save(captor.capture());
            List<RefreshToken> saved = captor.getAllValues();
            assertThat(saved.get(0).getUsedAt()).isNotNull();
            assertThat(saved.get(1).getTokenHash()).isNotEqualTo(oldHash);
        }

        @Test
        @DisplayName("Should detect reuse of previously rotated token and revoke entire token family")
        void verifyAndRotate_ReusedToken_RevokesFamilyAndThrows() {
            String reusedRawToken = "reused_old_token";
            String reusedHash = TokenHashUtils.sha256Hex(reusedRawToken);
            UUID familyId = UUID.randomUUID();

            RefreshToken usedToken = RefreshToken.builder()
                    .id(UUID.randomUUID())
                    .tokenHash(reusedHash)
                    .familyId(familyId)
                    .user(sampleUser)
                    .usedAt(Instant.now().minusSeconds(10))
                    .expiryDate(Instant.now().plusSeconds(3600))
                    .revoked(false)
                    .build();

            when(refreshTokenRepo.findByTokenHashForUpdate(reusedHash)).thenReturn(Optional.of(usedToken));

            assertThatThrownBy(() -> refreshTokenService.verifyAndRotate(reusedRawToken))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessageContaining("Refresh token reuse detected");

            verify(refreshTokenRepo).revokeFamily(familyId);
            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Should reject token belonging to a revoked family")
        void verifyAndRotate_RevokedFamilyToken_Throws() {
            String rawToken = "revoked_family_token";
            String hash = TokenHashUtils.sha256Hex(rawToken);
            UUID familyId = UUID.randomUUID();

            RefreshToken revokedToken = RefreshToken.builder()
                    .id(UUID.randomUUID())
                    .tokenHash(hash)
                    .familyId(familyId)
                    .user(sampleUser)
                    .expiryDate(Instant.now().plusSeconds(3600))
                    .revoked(true)
                    .build();

            when(refreshTokenRepo.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(revokedToken));

            assertThatThrownBy(() -> refreshTokenService.verifyAndRotate(rawToken))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessageContaining("Refresh token reuse detected");

            verify(refreshTokenRepo).revokeFamily(familyId);
            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Should throw BadCredentialsException when refresh token is not found")
        void verifyAndRotate_TokenNotFound_ThrowsException() {
            String missingHash = TokenHashUtils.sha256Hex("non_existent_token");
            when(refreshTokenRepo.findByTokenHashForUpdate(missingHash)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> refreshTokenService.verifyAndRotate("non_existent_token"))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessageContaining("Refresh token not found or invalid.");

            verify(refreshTokenRepo, never()).delete(any(RefreshToken.class));
            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Should delete expired refresh token and throw BadCredentialsException")
        void verifyAndRotate_ExpiredToken_DeletesAndThrowsException() {
            String expiredRawToken = "expired_token";
            String expiredHash = TokenHashUtils.sha256Hex(expiredRawToken);
            RefreshToken expiredToken = RefreshToken.builder()
                    .id(UUID.randomUUID())
                    .tokenHash(expiredHash)
                    .familyId(UUID.randomUUID())
                    .user(sampleUser)
                    .expiryDate(Instant.now().minusSeconds(100))
                    .revoked(false)
                    .build();

            when(refreshTokenRepo.findByTokenHashForUpdate(expiredHash)).thenReturn(Optional.of(expiredToken));

            assertThatThrownBy(() -> refreshTokenService.verifyAndRotate(expiredRawToken))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessageContaining("Refresh token has expired. Please login again.");

            verify(refreshTokenRepo).delete(expiredToken);
            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Should delete all user refresh tokens and throw AccountBannedException when user is banned")
        void verifyAndRotate_BannedUser_DeletesAndThrowsException() {
            String rawToken = "valid_token_banned_user";
            String hash = TokenHashUtils.sha256Hex(rawToken);
            User bannedUser = User.builder()
                    .id(UUID.randomUUID())
                    .hotdropId("banneduser")
                    .banned(true)
                    .build();
            RefreshToken token = RefreshToken.builder()
                    .id(UUID.randomUUID())
                    .tokenHash(hash)
                    .familyId(UUID.randomUUID())
                    .user(bannedUser)
                    .expiryDate(Instant.now().plusSeconds(1000))
                    .revoked(false)
                    .build();

            when(refreshTokenRepo.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(token));

            assertThatThrownBy(() -> refreshTokenService.verifyAndRotate(rawToken))
                    .isInstanceOf(AccountBannedException.class)
                    .hasMessageContaining("Your account has been banned.");

            verify(refreshTokenRepo).deleteByUser(bannedUser);
            verify(refreshTokenRepo, never()).save(any(RefreshToken.class));
        }
    }

    @Nested
    @DisplayName("Revocation Tests")
    class RevocationTests {

        @Test
        @DisplayName("revokeByRawToken should delete entire token family by token hash")
        void revokeByRawToken_DeletesFamily() {
            String raw = "logout-token";
            String hash = TokenHashUtils.sha256Hex(raw);
            UUID familyId = UUID.randomUUID();
            RefreshToken token = RefreshToken.builder()
                    .tokenHash(hash)
                    .familyId(familyId)
                    .user(sampleUser)
                    .build();

            when(refreshTokenRepo.findByTokenHash(hash)).thenReturn(Optional.of(token));

            refreshTokenService.revokeByRawToken(raw);

            verify(refreshTokenRepo).deleteByFamilyId(familyId);
        }

        @Test
        @DisplayName("revokeAllForUser should delete all tokens for user")
        void revokeAllForUser_DeletesAllTokens() {
            refreshTokenService.revokeAllForUser(sampleUser);
            verify(refreshTokenRepo).deleteByUser(sampleUser);
        }
    }
}

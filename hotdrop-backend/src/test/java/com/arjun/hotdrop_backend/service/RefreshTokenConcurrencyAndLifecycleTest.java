package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.entity.OtpVerification;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.mapper.AuthMapper;
import com.arjun.hotdrop_backend.mapper.UserMapper;
import com.arjun.hotdrop_backend.repository.OtpVerificationRepo;
import com.arjun.hotdrop_backend.repository.RefreshTokenRepo;
import com.arjun.hotdrop_backend.repository.RoleRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.impl.AuthServiceImpl;
import com.arjun.hotdrop_backend.service.impl.RefreshTokenServiceImpl;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.aop.framework.ProxyFactory;

import java.time.Instant;
import com.arjun.hotdrop_backend.config.TimeConfig;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RefreshTokenConcurrencyAndLifecycleTest {

    @Test
    @DisplayName("Concurrent refresh attempts with the same token allow exactly one rotation and revoke the family on collision")
    void concurrentRefreshAttempts_AllowExactlyOneRotation() throws Exception {
        RefreshTokenRepo repo = mock(RefreshTokenRepo.class);
        UserRepo userRepo = mock(UserRepo.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userRepo);
        ReflectionTestUtils.setField(service, "refreshExpirationMs", 604800000L);

        User user = User.builder()
                .id(UUID.randomUUID())
                .hotdropId("concurrent_dev")
                .email("c@hotdrop.io")
                .banned(false)
                .build();

        Map<String, RefreshToken> store = new ConcurrentHashMap<>();
        ReentrantLock dbRowLock = new ReentrantLock();

        when(userRepo.findByHotdropId("concurrent_dev")).thenReturn(Optional.of(user));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken rt = inv.getArgument(0);
            if (rt.getId() == null) {
                rt.setId(UUID.randomUUID());
            }
            store.put(rt.getTokenHash(), rt);
            return rt;
        });

        // Simulate PESSIMISTIC_WRITE row lock behavior
        when(repo.findByTokenHashForUpdate(anyString())).thenAnswer(inv -> {
            dbRowLock.lock();
            String hash = inv.getArgument(0);
            return Optional.ofNullable(store.get(hash));
        });
        when(repo.revokeFamily(any(UUID.class))).thenAnswer(inv -> {
            UUID fid = inv.getArgument(0);
            store.values().stream()
                    .filter(t -> fid.equals(t.getFamilyId()))
                    .forEach(t -> t.setRevoked(true));
            return 1;
        });

        RefreshToken initial = service.createRefreshToken("concurrent_dev");
        String initialRaw = initial.getToken();

        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger badCreds = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    RefreshToken rotated = service.verifyAndRotate(initialRaw);
                    assertThat(rotated.getToken()).isNotEqualTo(initialRaw);
                    successes.incrementAndGet();
                } catch (BadCredentialsException expected) {
                    badCreds.incrementAndGet();
                } finally {
                    if (dbRowLock.isHeldByCurrentThread()) {
                        dbRowLock.unlock();
                    }
                }
                return null;
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(5, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(badCreds.get()).isEqualTo(threads - 1);
        // Because collisions hit an already-used token, family revocation was triggered
        assertThat(store.values()).allMatch(RefreshToken::isRevoked);
    }

    @Test
    @DisplayName("@Transactional noRollbackFor commits expired/banned token deletion instead of rolling back")
    void verifyAndRotate_TransactionalNoRollbackForExpiredAndBanned() {
        RefreshTokenRepo repo = mock(RefreshTokenRepo.class);
        UserRepo userRepo = mock(UserRepo.class);
        RefreshTokenServiceImpl target = new RefreshTokenServiceImpl(repo, userRepo);
        ReflectionTestUtils.setField(target, "refreshExpirationMs", 604800000L);

        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenReturn(txStatus);

        ProxyFactory pf = new ProxyFactory(target);
        pf.addInterface(RefreshTokenService.class);
        pf.addAdvice(new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource()));
        RefreshTokenService proxied = (RefreshTokenService) pf.getProxy();

        User activeUser = User.builder().id(UUID.randomUUID()).hotdropId("u1").banned(false).build();
        String expiredRaw = "expired-raw";
        RefreshToken expiredToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .tokenHash(TokenHashUtils.sha256Hex(expiredRaw))
                .familyId(UUID.randomUUID())
                .user(activeUser)
                .expiryDate(Instant.now().minusSeconds(60))
                .build();
        when(repo.findByTokenHashForUpdate(expiredToken.getTokenHash())).thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> proxied.verifyAndRotate(expiredRaw))
                .isInstanceOf(BadCredentialsException.class);

        verify(repo).delete(expiredToken);
        verify(txManager).commit(txStatus);
        verify(txManager, never()).rollback(any(TransactionStatus.class));

        SimpleTransactionStatus bannedTxStatus = new SimpleTransactionStatus();
        reset(txManager);
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenReturn(bannedTxStatus);

        User bannedUser = User.builder().id(UUID.randomUUID()).hotdropId("u2").banned(true).build();
        String bannedRaw = "banned-raw";
        RefreshToken bannedToken = RefreshToken.builder()
                .id(UUID.randomUUID())
                .tokenHash(TokenHashUtils.sha256Hex(bannedRaw))
                .familyId(UUID.randomUUID())
                .user(bannedUser)
                .expiryDate(Instant.now().plusSeconds(600))
                .build();
        when(repo.findByTokenHashForUpdate(bannedToken.getTokenHash())).thenReturn(Optional.of(bannedToken));

        assertThatThrownBy(() -> proxied.verifyAndRotate(bannedRaw))
                .isInstanceOf(AccountBannedException.class);

        verify(repo).deleteByUser(bannedUser);
        verify(txManager).commit(bannedTxStatus);
        verify(txManager, never()).rollback(any(TransactionStatus.class));
    }

    @Test
    @DisplayName("resetPasswordWithOtp deletes OTP after 5 failed attempts and commits without rollback")
    void resetPasswordWithOtp_LocksOutAfterMaxFailedAttemptsAndCommits() {
        UserRepo userRepo = mock(UserRepo.class);
        RoleRepo roleRepo = mock(RoleRepo.class);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        TokenBlacklistService tokenBlacklistService = mock(TokenBlacklistService.class);
        EmailService emailService = mock(EmailService.class);
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        OtpVerificationRepo otpRepo = mock(OtpVerificationRepo.class);
        RefreshTokenRepo refreshTokenRepo = mock(RefreshTokenRepo.class);
        UserMapper userMapper = mock(UserMapper.class);
        JwtService jwtService = mock(JwtService.class);
        AuthMapper authMapper = mock(AuthMapper.class);

        AuthServiceImpl target = new AuthServiceImpl(
                userRepo, roleRepo, refreshTokenService, passwordEncoder,
                tokenBlacklistService, emailService, authenticationManager,
                otpRepo, refreshTokenRepo, userMapper, jwtService, authMapper
        );

        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenReturn(txStatus);

        ProxyFactory pf = new ProxyFactory(target);
        pf.addInterface(AuthService.class);
        pf.addAdvice(new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource()));
        AuthService proxied = (AuthService) pf.getProxy();

        OtpVerification otp = OtpVerification.builder()
                .id(UUID.randomUUID())
                .email("user@hotdrop.io")
                .otpHash("hashed")
                .expiryDate(TimeConfig.nowIst().plusMinutes(3))
                .failedAttempts(4)
                .build();

        when(otpRepo.findByEmail("user@hotdrop.io")).thenReturn(Optional.of(otp));
        when(passwordEncoder.matches("000000", "hashed")).thenReturn(false);

        com.arjun.hotdrop_backend.dto.ResetPasswordDto dto = new com.arjun.hotdrop_backend.dto.ResetPasswordDto();
        dto.setEmail("  USER@hotdrop.io ");
        dto.setOtp("000000");
        dto.setNewPassword("NewPass123!");

        assertThatThrownBy(() -> proxied.resetPasswordWithOtp(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Too many invalid OTP attempts");

        verify(otpRepo).delete(otp);
        verify(txManager).commit(txStatus);
        verify(txManager, never()).rollback(any(TransactionStatus.class));
    }
}

package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.mapper.AuthMapper;


import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.entity.OtpVerification;
import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.Role;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import com.arjun.hotdrop_backend.mapper.UserMapper;
import com.arjun.hotdrop_backend.repository.OtpVerificationRepo;
import com.arjun.hotdrop_backend.repository.RefreshTokenRepo;
import com.arjun.hotdrop_backend.repository.RoleRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.*;
import com.arjun.hotdrop_backend.utils.MaskUtils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

        @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendURL;

    private String getNormalizedFrontendUrl() {
        if (frontendURL == null || frontendURL.isBlank()) { return "http://localhost:5173"; }
        String first = frontendURL.split(",")[0].trim();
        return first.endsWith("/") ? first.substring(0, first.length() - 1) : first;
    }
    private static final int MAX_OTP_FAILED_ATTEMPTS = 5;

    private final UserRepo userRepo;
    private final RoleRepo roleRepo;
private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final TokenBlacklistService tokenBlacklistService;
    private final EmailService emailService;
    private final AuthenticationManager authenticationManager;
    private final OtpVerificationRepo otpVerificationRepo;
    private final RefreshTokenRepo refreshTokenRepo;
    private final UserMapper userMapper;
    private final JwtService jwtService;
    private final AuthMapper authMapper;


    @Transactional
    @Override
    public UserResponseDto register(RegisterRequestDto registerRequestDto) {
        String email = registerRequestDto.getEmail().trim().toLowerCase(Locale.ROOT);
        String hotdropId = registerRequestDto.getHotdropId().trim().toLowerCase(Locale.ROOT);

        if (!hotdropId.matches("^[a-zA-Z0-9_]+$")) {
            log.warn("Signup failed: Hotdrop ID {} has invalid characters", hotdropId);
            throw new IllegalArgumentException("Only letters, digits, and _ can be used in hotdropId");
        }

        log.info("Starting signup for {}: {}", hotdropId, MaskUtils.maskEmail(email));

        Optional<User> existingUserOpt = userRepo.findByEmail(email);

        User userToSave;

        if (existingUserOpt.isPresent()) {
            User existingUser = existingUserOpt.get();

            if (existingUser.isEmailVerified()) {
                log.warn("Signup failed: Email {} is already verified", MaskUtils.maskEmail(email));
                throw new IllegalArgumentException("Email already exists and is verified.");
            }


            Optional<User> hotdropIdOwner = userRepo.findByHotdropId(hotdropId);
            if (hotdropIdOwner.isPresent() && !hotdropIdOwner.get().getId().equals(existingUser.getId())) {
                log.warn("Signup failed: Hotdrop ID {} is already taken", hotdropId);
                throw new IllegalArgumentException("Hotdrop ID is already taken.");
            }

            existingUser.setHotdropId(hotdropId);
            existingUser.setFirstName(registerRequestDto.getFirstName().trim());
            existingUser.setLastName(registerRequestDto.getLastName().trim());
            existingUser.setPassword(passwordEncoder.encode(registerRequestDto.getPassword()));
            existingUser.setEmailVerified(false);
            String normalizedLocation = normalizeLocation(registerRequestDto.getLocation());
            if (normalizedLocation != null) {
                existingUser.setLocation(normalizedLocation);
            } else if (existingUser.getLocation() == null || existingUser.getLocation().isBlank()) {
                existingUser.setLocation(UserMapper.DEFAULT_LOCATION);
            }

            userToSave = userRepo.save(existingUser);
            log.info("Updated account details for user: {}", hotdropId);
        } else {

            if (userRepo.existsByHotdropId(hotdropId)) {
                log.warn("Signup failed: Hotdrop ID {} is already taken", hotdropId);
                throw new IllegalArgumentException("Hotdrop ID is already taken.");
            }

            Role defaultRole = roleRepo.findByRoleName(RoleType.USER)
                    .orElseThrow(() -> new ResourceNotFoundException("Default role 'USER' not found in database."));

            User newUser = User.builder()
                    .hotdropId(hotdropId)
                    .email(email)
                    .firstName(registerRequestDto.getFirstName().trim())
                    .lastName(registerRequestDto.getLastName().trim())
                    .password(passwordEncoder.encode(registerRequestDto.getPassword()))
                    .roles(Set.of(defaultRole))
                    .authProvider(AuthProvider.LOCAL)
                    .location(Optional.ofNullable(normalizeLocation(registerRequestDto.getLocation()))
                            .orElse(UserMapper.DEFAULT_LOCATION))
                    .emailVerified(false)
                    .build();

            userToSave = userRepo.save(newUser);
            log.info("Created user with ID: {}", userToSave.getId());
        }
        String verificationToken = jwtService.generateEmailVerificationToken(userToSave.getEmail());
        String verificationLink = getNormalizedFrontendUrl() + "/auth/verify-email?token=" + verificationToken;
        log.info("Sending verification email to [{}]", MaskUtils.maskEmail(userToSave.getEmail()));

        emailService.sendVerificationEmail(
                userToSave.getEmail(),
                userToSave.getFirstName(),
                verificationLink
        );

        return userMapper.toResponseDto(userToSave, 0, 0, 0);
    }
    @Transactional
    @Override
    public void reVerifyEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            log.warn("Email verification request has empty email");
            return;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        log.info("Sending verification email to: {}", MaskUtils.maskEmail(email));
        Optional<User> existingUser = userRepo.findByEmail(email);

        if (existingUser.isEmpty()) {
            log.warn("Verification requested for unregistered email: {}", MaskUtils.maskEmail(email));
            return;
        }

        User user = existingUser.get();



            if (user.isEmailVerified()) {
                log.info("Email already verified for user: {}", user.getHotdropId());
                return;

        }

        String token =
                jwtService.generateEmailVerificationToken(user.getEmail());

        String verificationLink =
                getNormalizedFrontendUrl() + "/auth/verify-email?token=" + token;
        log.info("Sending re-verification email to [{}]", MaskUtils.maskEmail(user.getEmail()));

        emailService.sendVerificationEmail(
                user.getEmail(),
                user.getFirstName(),
                verificationLink
        );

        log.info("Sent verification email for user: {}", user.getHotdropId());

    }
    @Override
    @Transactional
    public String verifyEmail(String token) {
        log.info("Checking email token.");

        String email = null;
        try {
            email = jwtService.getEmailFromToken(token);
        } catch (Exception e) {
            log.warn("Could not read email from token: {}", e.getMessage());
        }

        // 2. If the user associated with this token is already verified, return idempotent success!
        if (email != null) {
            Optional<User> existingUser = userRepo.findByEmail(email);
            if (existingUser.isPresent() && existingUser.get().isEmailVerified()) {
                log.info("User {} is already verified.", existingUser.get().getHotdropId());
                return "Email is already verified.";
            }
        }

        if (!jwtService.validateEmailToken(token)) {
            log.warn("Email token expired or invalid.");
            throw new IllegalArgumentException("Invalid or expired verification token.");
        }

        if (tokenBlacklistService.isTokenBlacklisted(token)) {
            log.warn("Email token already used.");
            throw new IllegalArgumentException("This verification link has already been used.");
        }

        if (email == null) {
            email = jwtService.getEmailFromToken(token);
        }

        final String userEmail = email;
        User user = userRepo.findByEmail(userEmail)
                .orElseThrow(() -> {
                    log.warn("No user found for email: {}", MaskUtils.maskEmail(userEmail));
                    return new IllegalArgumentException("User not found.");
                });

        if (user.isEmailVerified()) {
            log.info("User {} is already verified.", user.getHotdropId());
            return "Email is already verified.";
        }

        user.setEmailVerified(true);
        userRepo.save(user);
        long remainingMs = jwtService.getRemainingExpirationTime(token);
        tokenBlacklistService.blacklistToken(token, remainingMs);
        log.info("Email verified for user: {}", user.getHotdropId());
        return "Email verified successfully!";
    }

    @Override

    public AuthResultDto login(LoginRequestDto loginRequestDto) {
        String identifier = loginRequestDto.getHotdropIdOrEmail().trim().toLowerCase(Locale.ROOT);
        log.info("User logging in: {}", MaskUtils.maskIdentifier(identifier));

        User user = userRepo.findByHotdropId(identifier)
                .or(() -> userRepo.findByEmail(identifier))
                .orElseThrow(() -> {
                    log.warn("Login failed: no account found for identifier: {}", MaskUtils.maskIdentifier(identifier));
                    return new BadCredentialsException("Invalid Hotdrop ID/Email or password.");
                });

        if (user.getPassword() == null || user.getPassword().isBlank()) {
            log.warn("Password login attempted on social account: {}", user.getHotdropId());
            throw new BadCredentialsException("This account uses social login. Please sign in with Google or GitHub.");
        }

        if (!user.isEmailVerified()) {
            log.warn("Email not verified for user: {}", user.getHotdropId());
            throw new IllegalStateException("Please verify your email before logging in.");
        }

        if (user.isBanned()) {
            log.warn("Login blocked: user {} is banned.", user.getHotdropId());
            throw new AccountBannedException("Your account has been banned.");
        }

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(user.getHotdropId(), loginRequestDto.getPassword()));

        user.setLastLoginAt(TimeConfig.nowIst());
        String normalizedLocation = normalizeLocation(loginRequestDto.getLocation());
        if (normalizedLocation != null) {
            user.setLocation(normalizedLocation);
        } else if (user.getLocation() == null || user.getLocation().isBlank()) {
            user.setLocation(UserMapper.DEFAULT_LOCATION);
        }
        userRepo.save(user);
        String accessToken = jwtService.generateToken(authentication);
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user.getHotdropId());
        List<String> roles = user.getRoles().stream()
                .map(role -> role.getRoleName().name())
                .toList();

        LoginResponseDto responseDto = authMapper.toLoginResponseDto(user.getHotdropId(), user.getEmail(), roles);
        responseDto.setId(user.getId());
        log.info("User {} logged in successfully.", user.getHotdropId());
        return authMapper.toAuthResultDto(accessToken, refreshToken.getToken(), responseDto);
    }


    @Override
    @Transactional
    public void sendForgotPasswordOtp(ForgotPasswordRequestDto request) {
        String normalizedEmail = request.getEmail() != null ? request.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        log.info("Sending reset code to: {}", MaskUtils.maskEmail(normalizedEmail));

        User user = userRepo.findByEmail(normalizedEmail)
                .orElseThrow(() -> {
                    log.warn("Cannot reset password: no user found with email: {}", MaskUtils.maskEmail(normalizedEmail));
                    return new ResourceNotFoundException("No account registered with this email address.");
                });

        if (user.isBanned()) {
            log.warn("Password reset blocked: user {} is banned.", user.getHotdropId());
            throw new org.springframework.security.access.AccessDeniedException("Your account has been banned.");
        }

        java.security.SecureRandom random = new java.security.SecureRandom();
        int otpNum = 100000 + random.nextInt(900000);
        String otp = String.valueOf(otpNum);

        String hashedOtp = passwordEncoder.encode(otp);
        LocalDateTime expiry = TimeConfig.nowIst().plusMinutes(5);

        otpVerificationRepo.deleteByEmail(user.getEmail());
        otpVerificationRepo.flush();
        otpVerificationRepo.save(OtpVerification.builder()
                .email(user.getEmail())
                .otpHash(hashedOtp)
                .expiryDate(expiry)
                .failedAttempts(0)
                .build());

        emailService.sendOTP(user.getEmail(), user.getFirstName(), otp);
        log.info("Sent reset code for user: {}", user.getHotdropId());
    }

    @Override
    @Transactional(noRollbackFor = {IllegalArgumentException.class, BadCredentialsException.class, AccountBannedException.class})
    public void resetPasswordWithOtp(ResetPasswordDto request) {
        String normalizedEmail = request.getEmail() != null ? request.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        log.info("Resetting password for: {}", MaskUtils.maskEmail(normalizedEmail));

        OtpVerification otpVerification = otpVerificationRepo.findByEmail(normalizedEmail)
                .orElseThrow(() -> {
                    log.warn("Reset code not found for: {}", MaskUtils.maskEmail(normalizedEmail));
                    return new ResourceNotFoundException("OTP session not found or invalid request.");
                });

        if (otpVerification.getExpiryDate().isBefore(TimeConfig.nowIst())) {
            otpVerificationRepo.delete(otpVerification);
            log.warn("Reset code expired for: {}", MaskUtils.maskEmail(normalizedEmail));
            throw new IllegalArgumentException("OTP has expired. Please request a new one.");
        }

        if (!passwordEncoder.matches(request.getOtp(), otpVerification.getOtpHash())) {
            int attempts = otpVerification.getFailedAttempts() + 1;
            if (attempts >= MAX_OTP_FAILED_ATTEMPTS) {
                otpVerificationRepo.delete(otpVerification);
                log.warn("Too many failed reset attempts for: {}; invalidated OTP.", MaskUtils.maskEmail(normalizedEmail));
                throw new IllegalArgumentException("Too many invalid OTP attempts. Please request a new OTP.");
            }
            otpVerification.setFailedAttempts(attempts);
            otpVerificationRepo.save(otpVerification);
            log.warn("Wrong reset code for: {} (attempt {})", MaskUtils.maskEmail(normalizedEmail), attempts);
            throw new IllegalArgumentException("Invalid OTP entered.");
        }

        User user = userRepo.findByEmail(normalizedEmail)
                .orElseThrow(() -> {
                    log.warn("User not found for email: {}", MaskUtils.maskEmail(normalizedEmail));
                    return new ResourceNotFoundException("User not found.");
                });

        if (user.isBanned()) {
            otpVerificationRepo.delete(otpVerification);
            log.warn("Password reset blocked: user {} is banned.", user.getHotdropId());
            throw new AccountBannedException("Your account has been banned.");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepo.save(user);

        otpVerificationRepo.delete(otpVerification);
        refreshTokenService.revokeAllForUser(user);
        log.info("Updated password and revoked all refresh tokens for user: {}", user.getHotdropId());
    }

    @Transactional
    @Override
    public void logout(String accessToken, String refreshToken) {
        log.info("Logging out user.");

        blacklistAccessToken(accessToken);

        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revokeByRawToken(refreshToken);
        }

        log.info("User logged out successfully.");
    }

    @Transactional
    @Override
    public void logoutAll(String hotdropId, String accessToken) {
        log.info("Logging out all sessions for user: {}", MaskUtils.maskIdentifier(hotdropId));

        blacklistAccessToken(accessToken);

        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with hotdropId: " + hotdropId));
        refreshTokenService.revokeAllForUser(user);
        log.info("Logged out all sessions for user: {}", MaskUtils.maskIdentifier(hotdropId));
    }

    private void blacklistAccessToken(String accessToken) {
        if (accessToken != null && !accessToken.isBlank()) {
            String cleanToken = accessToken.startsWith("Bearer ")
                    ? accessToken.substring(7).trim()
                    : accessToken.trim();

            long remainingTtl = jwtService.getRemainingExpirationTime(cleanToken);

            if (remainingTtl > 0) {
                tokenBlacklistService.blacklistToken(cleanToken, remainingTtl);
                log.info("Logged out token for {} ms.", remainingTtl);
            }
        }
    }

    @Transactional
    @Override
    public void setPassword(String hotdropId, SetPasswordRequestDto request) {
        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with hotdropId: " + hotdropId));

        if (user.getPassword() != null && !user.getPassword().isBlank()) {
            throw new IllegalStateException("Password is already set. Please use change password instead.");
        }

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("New password and confirm password do not match.");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepo.save(user);
        refreshTokenService.revokeAllForUser(user);
        log.info("Password set successfully and existing sessions revoked for user: {}", hotdropId);
    }

    @Transactional
    @Override
    public void changePassword(String hotdropId, ChangePasswordRequestDto request) {
        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with hotdropId: " + hotdropId));

        if (user.getPassword() == null || user.getPassword().isBlank()) {
            throw new IllegalStateException("No password currently set. Please use set password instead.");
        }

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new BadCredentialsException("Current password is incorrect.");
        }

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("New password and confirm password do not match.");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepo.save(user);
        refreshTokenService.revokeAllForUser(user);
        log.info("Password changed successfully and existing sessions revoked for user: {}", hotdropId);
    }

    private String normalizeLocation(String location) {
        if (location == null || location.isBlank()) {
            return null;
        }
        String trimmed = location.trim();
        if (trimmed.length() > 150) {
            return trimmed.substring(0, 150);
        }
        return trimmed;
    }
}







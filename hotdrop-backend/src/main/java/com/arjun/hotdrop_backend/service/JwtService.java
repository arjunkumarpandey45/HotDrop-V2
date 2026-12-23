package com.arjun.hotdrop_backend.service;

import org.springframework.security.core.Authentication;

public interface JwtService {
    String extractHotdropId(String token);
    String getEmailFromToken(String token);
    boolean validateEmailToken(String token);
    String generateToken(Authentication authentication);
    boolean validateJwtToken(String authToken);
    String generateTokenFromHotdropId(String hotdropId);
    String generateEmailVerificationToken(String email);
    long getRemainingExpirationTime(String token);
    long getJwtExpirationSeconds();
}

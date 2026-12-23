package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

@Slf4j
@Service
public class JwtServiceImpl implements JwtService {
    private static final String CLAIM_PURPOSE = "purpose";
    private static final String PURPOSE_ACCESS = "ACCESS_TOKEN";
    private static final String PURPOSE_VERIFICATION = "EMAIL_VERIFICATION";
    private static final String ISSUER = "hotdrop-backend";
    private static final String AUDIENCE = "hotdrop-app";

    @Value("${SECRET_KEY}")
    private String secretKey;

    @Value("${app.jwt.email-verification-expiration-ms}")
    private long emailTokenExpirationMs;

    @Value("${app.jwt.jwt-expiration-ms}")
    private long jwtExpirationMs;

    private Claims extractAllClaims(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(getSignInKey())
                    .requireIssuer(ISSUER)
                    .requireAudience(AUDIENCE)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (Exception e) {
            log.warn("Could not read token claims: {}", e.getMessage());
            throw e;
        }
    }

    @Override
    public String extractHotdropId(String token) {
        log.debug("Getting username from token.");
        Claims claims = extractAllClaims(token);
        if (!PURPOSE_ACCESS.equals(claims.get(CLAIM_PURPOSE))) {
            throw new JwtException("Token is not a valid access token");
        }
        return claims.getSubject();
    }

    @Override
    public String getEmailFromToken(String token) {
        log.debug("Getting email from token.");
        try {
            Claims claims = extractAllClaims(token);
            if (!PURPOSE_VERIFICATION.equals(claims.get(CLAIM_PURPOSE))) {
                throw new JwtException("Token is not an email verification token");
            }
            return claims.getSubject();
        } catch (ExpiredJwtException e) {
            Claims claims = e.getClaims();
            if (claims != null
                    && ISSUER.equals(claims.getIssuer())
                    && claims.getAudience() != null && claims.getAudience().contains(AUDIENCE)
                    && PURPOSE_VERIFICATION.equals(claims.get(CLAIM_PURPOSE))) {
                return claims.getSubject();
            }
            throw e;
        }
    }

    @Override
    public String generateEmailVerificationToken(String email) {
        log.info("Creating verification token for: {}", MaskUtils.maskEmail(email));
        Date now = new Date();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(email)
                .claim(CLAIM_PURPOSE, PURPOSE_VERIFICATION)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + emailTokenExpirationMs))
                .signWith(getSignInKey())
                .compact();
    }

    @Override
    public boolean validateEmailToken(String token) {
        log.debug("Checking verification token.");
        try {
            Claims claims = extractAllClaims(token);
            boolean isValid = PURPOSE_VERIFICATION.equals(claims.get(CLAIM_PURPOSE))
                    && claims.getExpiration().after(new Date());
            if (!isValid) {
                log.warn("Verification token is expired or invalid.");
            }
            return isValid;
        } catch (Exception e) {
            log.warn("Failed to verify token: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean validateJwtToken(String authToken) {
        try {
            Claims claims = extractAllClaims(authToken);
            return PURPOSE_ACCESS.equals(claims.get(CLAIM_PURPOSE))
                    && claims.getExpiration().after(new Date());
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Invalid access token: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public String generateTokenFromHotdropId(String hotdropId) {
        log.info("Creating token for user: {}", MaskUtils.maskIdentifier(hotdropId));
        Date now = new Date();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(hotdropId)
                .claim(CLAIM_PURPOSE, PURPOSE_ACCESS)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + jwtExpirationMs))
                .signWith(getSignInKey())
                .compact();
    }

    @Override
    public String generateToken(Authentication authentication) {
        UserDetails userPrincipal = (UserDetails) authentication.getPrincipal();
        return generateTokenFromHotdropId(userPrincipal.getUsername());
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    @Override
    public long getRemainingExpirationTime(String token) {
        log.debug("Checking how long the token is valid for.");
        try {
            Claims claims = extractAllClaims(token);
            long diff = claims.getExpiration().getTime() - System.currentTimeMillis();
            return Math.max(0, diff);
        } catch (Exception e) {
            log.warn("Token has already expired: {}", e.getMessage());
            return 0;
        }
    }

    @Override
    public long getJwtExpirationSeconds() {
        return jwtExpirationMs > 0 ? Math.max(1L, jwtExpirationMs / 1000L) : 15L * 60;
    }
}

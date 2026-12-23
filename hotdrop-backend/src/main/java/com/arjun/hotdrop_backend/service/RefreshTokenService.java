package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.entity.RefreshToken;
import com.arjun.hotdrop_backend.entity.User;

public interface RefreshTokenService {
    RefreshToken createRefreshToken(String hotdropId);

    RefreshToken verifyAndRotate(String tokenString);

    void revokeByRawToken(String rawToken);

    void revokeAllForUser(User user);

    long getRefreshExpirationSeconds();
}

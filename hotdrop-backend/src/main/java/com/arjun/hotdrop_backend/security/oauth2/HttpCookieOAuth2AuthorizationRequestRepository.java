package com.arjun.hotdrop_backend.security.oauth2;

import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.JwtService;
import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.arjun.hotdrop_backend.service.impl.OAuth2AccountServiceImpl;
import com.arjun.hotdrop_backend.utils.CookieUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

import java.io.*;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

@Slf4j
@Component
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME = "oauth2_auth_request";
    public static final String REDIRECT_URI_PARAM_COOKIE_NAME = "redirect_uri";
    private static final int COOKIE_EXPIRE_SECONDS = 180;

    private static final ObjectInputFilter DESERIALIZATION_FILTER =
            ObjectInputFilter.Config.createFilter(
                    "org.springframework.security.oauth2.core.**;" +
                    "java.util.**;" +
                    "java.lang.**;" +
                    "!*"
            );

    @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendUrl;

    private final RedisTemplate<String, String> redisTemplate;
    private final JwtService jwtService;
    private final UserRepo userRepo;
    private final TokenBlacklistService tokenBlacklistService;
    private final CookieProperties cookieProperties;

    public HttpCookieOAuth2AuthorizationRequestRepository() {
        this(null, null, null, null, new CookieProperties());
    }

    public HttpCookieOAuth2AuthorizationRequestRepository(
            RedisTemplate<String, String> redisTemplate,
            JwtService jwtService,
            UserRepo userRepo,
            TokenBlacklistService tokenBlacklistService) {
        this(redisTemplate, jwtService, userRepo, tokenBlacklistService, new CookieProperties());
    }

    @Autowired
    public HttpCookieOAuth2AuthorizationRequestRepository(
            @Autowired(required = false) RedisTemplate<String, String> redisTemplate,
            @Autowired(required = false) JwtService jwtService,
            @Autowired(required = false) UserRepo userRepo,
            @Autowired(required = false) TokenBlacklistService tokenBlacklistService,
            @Autowired(required = false) CookieProperties cookieProperties) {
        this.redisTemplate = redisTemplate;
        this.jwtService = jwtService;
        this.userRepo = userRepo;
        this.tokenBlacklistService = tokenBlacklistService;
        this.cookieProperties = cookieProperties != null ? cookieProperties : new CookieProperties();
    }

    private boolean isSecure(HttpServletRequest request) {
        return (cookieProperties != null && cookieProperties.isSecure()) ||
                (request != null && request.isSecure()) ||
                (frontendUrl != null && frontendUrl.startsWith("https://"));
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String cookieVal = CookieUtils.extractCookie(request, OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        if (cookieVal == null || cookieVal.isBlank()) {
            return null;
        }
        return deserialize(cookieVal);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequestCookies(request, response);
            return;
        }

        // Rule A: Reject account linking initiation while logged in
        boolean isLinkAction = request != null && "link".equalsIgnoreCase(request.getParameter("action"));
        boolean authenticated = isAuthenticatedUser(request);

        if (isLinkAction || authenticated) {
            log.warn("OAuth2 account linking rejected: initiating linking while authenticated or via action=link is prohibited.");
            if (redisTemplate != null) {
                redisTemplate.delete(OAuth2AccountServiceImpl.LINK_INTENT_PREFIX + authorizationRequest.getState());
                redisTemplate.delete(OAuth2AccountServiceImpl.LINK_UNAUTHORIZED_PREFIX + authorizationRequest.getState());
            }
            throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException(
                    new org.springframework.security.oauth2.core.OAuth2Error("linking_prohibited",
                            "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page.",
                            null),
                    "Account linking cannot be initiated by an authenticated user. Please sign out and continue from the login page."
            );
        }

        // Rule C: Ensure unauthenticated login requests do not inherit stale linking intent from previous sessions
        if (redisTemplate != null) {
            redisTemplate.delete(OAuth2AccountServiceImpl.LINK_INTENT_PREFIX + authorizationRequest.getState());
            redisTemplate.delete(OAuth2AccountServiceImpl.LINK_UNAUTHORIZED_PREFIX + authorizationRequest.getState());
        }

        String serialized = serialize(authorizationRequest);
        ResponseCookie cookie = ResponseCookie.from(OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME, serialized)
                .path("/")
                .httpOnly(true)
                .maxAge(COOKIE_EXPIRE_SECONDS)
                .sameSite(cookieProperties.getSameSite())
                .secure(isSecure(request))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private boolean isAuthenticatedUser(HttpServletRequest request) {
        String token = CookieUtils.extractCookie(request, "accessToken");
        if (token == null || token.isBlank()) {
            String authHeader = request != null ? request.getHeader("Authorization") : null;
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                token = authHeader.substring(7).trim();
            }
        }

        if (token != null && !token.isBlank() && jwtService != null && userRepo != null) {
            boolean blacklisted = tokenBlacklistService != null && tokenBlacklistService.isTokenBlacklisted(token);
            if (!blacklisted && jwtService.validateJwtToken(token)) {
                String hotdropId = jwtService.extractHotdropId(token);
                if (hotdropId != null && !hotdropId.isBlank()) {
                    Optional<User> userOpt = userRepo.findByHotdropId(hotdropId);
                    if (userOpt.isPresent() && !userOpt.get().isBanned()) {
                        return true;
                    }
                }
            }
        }

        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth.isAuthenticated() && auth.getName() != null && !auth.getName().isBlank()
                    && !"anonymousUser".equalsIgnoreCase(auth.getName())) {
                if (userRepo != null) {
                    Optional<User> userOpt = userRepo.findByHotdropId(auth.getName());
                    return userOpt.isPresent() && !userOpt.get().isBanned();
                }
                return true;
            }
        }
        return false;
    }

    @Deprecated
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request) {
        return this.loadAuthorizationRequest(request);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                 HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = this.loadAuthorizationRequest(request);
        removeAuthorizationRequestCookies(request, response);
        return authorizationRequest;
    }

    public void removeAuthorizationRequestCookies(HttpServletRequest request, HttpServletResponse response) {
        deleteCookie(request, response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        deleteCookie(request, response, REDIRECT_URI_PARAM_COOKIE_NAME);
    }

    private void deleteCookie(HttpServletRequest request, HttpServletResponse response, String cookieName) {
        ResponseCookie cookie = ResponseCookie.from(cookieName, "")
                .path("/")
                .httpOnly(true)
                .maxAge(0)
                .sameSite(cookieProperties.getSameSite())
                .secure(isSecure(request))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String serialize(OAuth2AuthorizationRequest request) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(request);
            oos.flush();
            return Base64.getUrlEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            log.error("Failed to serialize OAuth2AuthorizationRequest", e);
            throw new IllegalArgumentException("Could not serialize authorization request", e);
        }
    }

    private OAuth2AuthorizationRequest deserialize(String cookieVal) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(Base64.getUrlDecoder().decode(cookieVal));
             ObjectInputStream ois = new ObjectInputStream(bais)) {
            ois.setObjectInputFilter(DESERIALIZATION_FILTER);
            Object obj = ois.readObject();
            if (obj instanceof OAuth2AuthorizationRequest authRequest) {
                return authRequest;
            }
            log.warn("Deserialized object is not an OAuth2AuthorizationRequest: {}", obj != null ? obj.getClass().getName() : "null");
            return null;
        } catch (Exception e) {
            log.warn("Failed to deserialize OAuth2AuthorizationRequest from cookie: {}", e.getMessage());
            return null;
        }
    }
}

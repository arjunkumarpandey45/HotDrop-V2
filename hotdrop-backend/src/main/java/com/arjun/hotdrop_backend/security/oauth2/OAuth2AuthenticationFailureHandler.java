package com.arjun.hotdrop_backend.security.oauth2;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2AuthenticationFailureHandler extends SimpleUrlAuthenticationFailureHandler {

    @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendUrl;

    private final HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;

    private String getNormalizedFrontendUrl() {
        if (frontendUrl == null || frontendUrl.isBlank()) {
            return "http://localhost:5173";
        }
        String first = frontendUrl.split(",")[0].trim();
        return first.endsWith("/") ? first.substring(0, first.length() - 1) : first;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        authorizationRequestRepository.removeAuthorizationRequestCookies(request, response);

        log.warn("OAuth2 authentication failure: {}", exception.getMessage());

        String errorMessage = "Authentication failed";
        if (exception instanceof org.springframework.security.oauth2.core.OAuth2AuthenticationException oauth2Exception
                && oauth2Exception.getError() != null
                && oauth2Exception.getError().getDescription() != null
                && !oauth2Exception.getError().getDescription().isBlank()) {
            errorMessage = oauth2Exception.getError().getDescription();
        } else if (exception.getLocalizedMessage() != null && !exception.getLocalizedMessage().isBlank()) {
            errorMessage = exception.getLocalizedMessage();
        } else if (exception.getMessage() != null && !exception.getMessage().isBlank()) {
            errorMessage = exception.getMessage();
        }

        if (errorMessage.toLowerCase(java.util.Locale.ROOT).contains("banned")
                || (exception.getMessage() != null && exception.getMessage().toLowerCase(java.util.Locale.ROOT).contains("banned"))
                || (exception.getCause() != null && exception.getCause().getMessage() != null && exception.getCause().getMessage().toLowerCase(java.util.Locale.ROOT).contains("banned"))) {
            errorMessage = "account_banned";
        }

        String targetUrl = UriComponentsBuilder.fromUriString(getNormalizedFrontendUrl() + "/oauth2/redirect")
                .queryParam("error", errorMessage)
                .build().toUriString();

        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }
}

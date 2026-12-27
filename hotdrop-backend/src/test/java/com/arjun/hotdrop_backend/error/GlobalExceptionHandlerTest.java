package com.arjun.hotdrop_backend.error;

import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        ErrorMapper errorMapper = new ErrorMapper();
        exceptionHandler = new GlobalExceptionHandler(errorMapper);
        request = new MockHttpServletRequest();
        request.setRequestURI("/users/update-profile/");
    }

    @Test
    @DisplayName("NoResourceFoundException should return 404 NOT_FOUND instead of 500")
    void handleNoResourceFoundException_Returns404NotFound() {
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.PUT, "users/update-profile");

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleNoResourceFoundException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getError()).isEqualTo("Not Found");
        assertThat(response.getBody().getPath()).isEqualTo("/users/update-profile/");
    }

    @Test
    @DisplayName("BindException should return 400 BAD_REQUEST with validation errors")
    void handleBindException_Returns400BadRequest() {
        Object target = new Object();
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(target, "profileUpdateRequestDto");
        bindingResult.addError(new FieldError("profileUpdateRequestDto", "bio", "Bio cannot exceed 250 characters"));
        BindException ex = new BindException(bindingResult);

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleValidationExceptions(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(400);
        assertThat(response.getBody().getError()).isEqualTo("Validation Failed");
        assertThat(response.getBody().getValidationErrors()).containsEntry("bio", "Bio cannot exceed 250 characters");
    }

    @Test
    @DisplayName("MethodArgumentTypeMismatchException should return 400 BAD_REQUEST")
    void handleMethodArgumentTypeMismatch_Returns400BadRequest() {
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "invalid-uuid",
                java.util.UUID.class,
                "userIdFromParams",
                null,
                null
        );

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleMethodArgumentTypeMismatch(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).contains("userIdFromParams");
    }

    @Test
    @DisplayName("AccessDeniedException should return 403 FORBIDDEN")
    void handleAccessDeniedException_Returns403Forbidden() {
        AccessDeniedException ex = new AccessDeniedException("Access Denied: You are not the owner of this profile");

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleAccessDeniedException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("HttpRequestMethodNotSupportedException should return 405 METHOD_NOT_ALLOWED")
    void handleMethodNotSupported_Returns405MethodNotAllowed() {
        HttpRequestMethodNotSupportedException ex = new HttpRequestMethodNotSupportedException("POST", Collections.singletonList("PUT"));

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleMethodNotSupported(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(405);
    }

    @Test
    @DisplayName("HttpMediaTypeNotSupportedException should return 415 UNSUPPORTED_MEDIA_TYPE")
    void handleMediaTypeNotSupported_Returns415UnsupportedMediaType() {
        HttpMediaTypeNotSupportedException ex = new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_JSON_VALUE);

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleMediaTypeNotSupported(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(415);
    }

    @Test
    @DisplayName("BadCredentialsException on /auth/refresh preserves refresh error message while /auth/login stays generic")
    void handleBadCredentials_RefreshVsLoginMessage() {
        MockHttpServletRequest refreshReq = new MockHttpServletRequest();
        refreshReq.setRequestURI("/auth/refresh");
        ResponseEntity<ApiErrorResponseDto> refreshRes = exceptionHandler.handleBadCredentials(
                new org.springframework.security.authentication.BadCredentialsException("Refresh token not found or invalid."),
                refreshReq
        );
        assertThat(refreshRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refreshRes.getBody()).isNotNull();
        assertThat(refreshRes.getBody().getMessage()).isEqualTo("Refresh token not found or invalid.");

        MockHttpServletRequest loginReq = new MockHttpServletRequest();
        loginReq.setRequestURI("/auth/login");
        ResponseEntity<ApiErrorResponseDto> loginRes = exceptionHandler.handleBadCredentials(
                new org.springframework.security.authentication.BadCredentialsException("Wrong password"),
                loginReq
        );
        assertThat(loginRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(loginRes.getBody()).isNotNull();
        assertThat(loginRes.getBody().getMessage()).isEqualTo("Invalid HotDrop ID, email, or password.");
    }

    @Test
    @DisplayName("RateLimitExceededException should return 429 TOO_MANY_REQUESTS")
    void handleRateLimitExceeded_Returns429TooManyRequests() {
        RateLimitExceededException ex = new RateLimitExceededException("Rate limit exceeded. Please wait.");

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleRateLimitExceeded(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(429);
        assertThat(response.getBody().getError()).isEqualTo("Too Many Requests");
        assertThat(response.getBody().getMessage()).isEqualTo("Rate limit exceeded. Please wait.");
    }

    @Test
    @DisplayName("RateLimiterUnavailableException should return 503 SERVICE_UNAVAILABLE with safe message")
    void handleRateLimiterUnavailable_Returns503ServiceUnavailable() {
        RateLimiterUnavailableException ex = new RateLimiterUnavailableException(
                "Redis connection refused: sensitive-internal-host:6379",
                new RuntimeException("Connection refused")
        );

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleRateLimiterUnavailable(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(503);
        assertThat(response.getBody().getError()).isEqualTo("Service Unavailable");
        // Verify no internal infrastructure details or exception messages are leaked in the response
        assertThat(response.getBody().getMessage()).doesNotContain("sensitive-internal-host");
        assertThat(response.getBody().getMessage()).doesNotContain("6379");
        assertThat(response.getBody().getMessage()).contains("Rate limiting service is temporarily unavailable");
    }

    @Test
    @DisplayName("Generic Exception should return 500 INTERNAL_SERVER_ERROR")
    void handleGlobalException_Returns500InternalServerError() {
        RuntimeException ex = new RuntimeException("Unexpected internal failure");

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleGlobalException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(500);
    }

    @Test
    @DisplayName("MaxUploadSizeExceededException should return 413 PAYLOAD_TOO_LARGE")
    void handleMaxUploadSizeExceeded_Returns413PayloadTooLarge() {
        MaxUploadSizeExceededException ex = new MaxUploadSizeExceededException(20L * 1024 * 1024);

        ResponseEntity<ApiErrorResponseDto> response = exceptionHandler.handleMaxUploadSizeExceeded(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(413);
        assertThat(response.getBody().getMessage()).contains("5 MB");
        assertThat(response.getBody().getMessage()).contains("20 MB");
    }
}

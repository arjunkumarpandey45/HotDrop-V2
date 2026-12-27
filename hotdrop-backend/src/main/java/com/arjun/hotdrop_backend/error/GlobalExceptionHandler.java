package com.arjun.hotdrop_backend.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import java.beans.PropertyEditorSupport;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.LockedException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final ErrorMapper errorMapper;

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.registerCustomEditor(MultipartFile.class, new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(null);
            }
        });
    }

    private String getRequestId() {
        String reqId = MDC.get("requestId");
        return (reqId != null && !reqId.isBlank()) ? reqId : null;
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ApiErrorResponseDto> handleValidationExceptions(
            Exception ex, HttpServletRequest request) {

        BindingResult bindingResult = (ex instanceof MethodArgumentNotValidException manve)
                ? manve.getBindingResult()
                : ((BindException) ex).getBindingResult();

        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : bindingResult.getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }

        log.warn("Validation failed at [{}] with {} errors", request.getRequestURI(), errors.size());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.BAD_REQUEST.value(),
                "Validation Failed",
                "Validation failed.",
                request.getRequestURI(),
                getRequestId()
        );
        errorResponse.setValidationErrors(errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiErrorResponseDto> handleRateLimitExceeded(
            RateLimitExceededException ex, HttpServletRequest request) {

        log.warn("Too many requests at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.TOO_MANY_REQUESTS.value(), HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(errorResponse);
    }

    @ExceptionHandler(RateLimiterUnavailableException.class)
    public ResponseEntity<ApiErrorResponseDto> handleRateLimiterUnavailable(
            RateLimiterUnavailableException ex, HttpServletRequest request) {

        String requestId = getRequestId();
        log.error("Rate limit service unavailable at [{}] (request ID: {}): {}",
                request.getRequestURI(), requestId, ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase(),
                "Rate limiting service is temporarily unavailable. Please try again soon.",
                request.getRequestURI(),
                requestId
        );

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(errorResponse);
    }

    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<ApiErrorResponseDto> handleExternalServiceException(
            ExternalServiceException ex, HttpServletRequest request) {

        String requestId = getRequestId();
        log.error("External service failed at [{}] (request ID: {}): {}",
                request.getRequestURI(), requestId, ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.BAD_GATEWAY.value(),
                HttpStatus.BAD_GATEWAY.getReasonPhrase(),
                "Image upload service is temporarily unavailable. Please try again soon.",
                request.getRequestURI(),
                requestId
        );

        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(errorResponse);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponseDto> handleBadCredentials(
            BadCredentialsException ex, HttpServletRequest request) {

        log.warn("Authentication failed at [{}]: {}", request.getRequestURI(), ex.getMessage());

        String uri = request.getRequestURI();
        boolean preserveSpecificMessage = uri != null && (
                uri.contains("/auth/refresh")
                        || uri.contains("/auth/change-password")
                        || uri.contains("/users/oauth2/unlink")
        );

        String message = preserveSpecificMessage && ex.getMessage() != null && !ex.getMessage().isBlank()
                ? ex.getMessage()
                : "Invalid HotDrop ID, email, or password.";

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.UNAUTHORIZED.value(), HttpStatus.UNAUTHORIZED.getReasonPhrase(), message, request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorResponse);
    }

    @ExceptionHandler({AccountBannedException.class, LockedException.class})
    public ResponseEntity<ApiErrorResponseDto> handleBannedAccountException(
            RuntimeException ex, HttpServletRequest request) {

        log.warn("Banned account blocked at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "Your account has been banned.",
                request.getRequestURI(),
                getRequestId()
        );
        errorResponse.setErrorCode("ACCOUNT_BANNED");

        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponse);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponseDto> handleAccessDeniedException(
            AccessDeniedException ex, HttpServletRequest request) {

        log.warn("Access denied at [{}]: {}", request.getRequestURI(), ex.getMessage());

        String message = (ex.getMessage() != null && ex.getMessage().toLowerCase(java.util.Locale.ROOT).contains("banned"))
                ? "Your account has been banned."
                : "You do not have permission to access this resource.";

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.FORBIDDEN.value(), HttpStatus.FORBIDDEN.getReasonPhrase(), message, request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponse);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponseDto> handleResourceNotFoundException(
            ResourceNotFoundException ex, HttpServletRequest request) {

        log.warn("Not found at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.NOT_FOUND.value(), HttpStatus.NOT_FOUND.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponseDto> handleIllegalArgumentException(
            IllegalArgumentException ex, HttpServletRequest request) {

        log.warn("Invalid input at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiErrorResponseDto> handleIllegalStateException(
            IllegalStateException ex, HttpServletRequest request) {

        log.warn("Invalid request at [{}]: {}", request.getRequestURI(), ex.getMessage());

        if (ex.getMessage() != null && ex.getMessage().toLowerCase(Locale.ROOT).contains("banned")) {
            ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                    HttpStatus.FORBIDDEN.value(),
                    HttpStatus.FORBIDDEN.getReasonPhrase(),
                    "Your account has been banned.",
                    request.getRequestURI(),
                    getRequestId()
            );
            errorResponse.setErrorCode("ACCOUNT_BANNED");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponse);
        }

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), getRequestId());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponseDto> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpServletRequest request) {

        log.warn("Route not found at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.NOT_FOUND.value(),
                HttpStatus.NOT_FOUND.getReasonPhrase(),
                "Not found: " + request.getRequestURI(),
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMethodArgumentTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {

        log.warn("Invalid parameter type at [{}]: {}", request.getRequestURI(), ex.getMessage());

        String message = String.format("Parameter '%s' has invalid value: %s", ex.getName(), ex.getValue());
        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                message,
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponseDto> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {

        Map<String, String> errors = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            errors.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage());
        }

        log.warn("Validation error at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.BAD_REQUEST.value(),
                "Validation Failed",
                "Validation failed.",
                request.getRequestURI(),
                getRequestId()
        );
        errorResponse.setValidationErrors(errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {

        log.warn("HTTP method not supported at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                HttpStatus.METHOD_NOT_ALLOWED.getReasonPhrase(),
                ex.getMessage(),
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(errorResponse);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {

        log.warn("Media type not supported at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE.value(),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE.getReasonPhrase(),
                ex.getMessage(),
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(errorResponse);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {

        log.warn("Upload size exceeded at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.PAYLOAD_TOO_LARGE.value(),
                HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
                "Uploaded image(s) exceed the maximum allowed size limit (5 MB per image / 20 MB total for posts, 5 MB for profile image).",
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(errorResponse);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponseDto> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request) {

        log.warn("Database conflict at [{}]: {}", request.getRequestURI(), ex.getMessage());

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                "A conflict occurred due to existing data or concurrent operation. " + (ex.getMessage() != null ? ex.getMessage() : ""),
                request.getRequestURI(),
                getRequestId()
        );

        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponse);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponseDto> handleGlobalException(
            Exception ex, HttpServletRequest request) {

        String requestId = getRequestId();
        log.error("Error at [{}] (request ID {}): {}", request.getRequestURI(), requestId, ex.getMessage(), ex);

        ApiErrorResponseDto errorResponse = errorMapper.toApiErrorResponseDto(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                "Something went wrong. Reference ID: " + (requestId != null ? requestId : "N/A"),
                request.getRequestURI(),
                requestId
        );

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }
}

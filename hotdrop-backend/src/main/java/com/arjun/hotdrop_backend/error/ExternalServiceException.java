package com.arjun.hotdrop_backend.error;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when an external dependency (such as Cloudinary) encounters an unrecoverable
 * or exhausted transient communication failure (e.g., HTTP 502, 503, 504, network timeout).
 */
@ResponseStatus(HttpStatus.BAD_GATEWAY)
public class ExternalServiceException extends RuntimeException {

    public ExternalServiceException(String message) {
        super(message);
    }

    public ExternalServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}

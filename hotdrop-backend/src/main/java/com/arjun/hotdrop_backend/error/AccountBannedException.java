package com.arjun.hotdrop_backend.error;

/**
 * Thrown when an operation is blocked because the target user account has been banned.
 */
public class AccountBannedException extends RuntimeException {
    public AccountBannedException(String message) {
        super(message);
    }
}

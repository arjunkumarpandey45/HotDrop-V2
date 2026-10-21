package com.arjun.hotdrop_backend.config;

import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Centralized configuration properties for HTTP cookie security across authentication flows.
 */
@Component
@ConfigurationProperties(prefix = "app.cookie")
@NoArgsConstructor
@AllArgsConstructor
public class CookieProperties {

    /**
     * Whether cookies should have the Secure attribute (HTTPS only).
     * Defaults to false for local development, true in production environments (e.g. Render).
     */
    private boolean secure = false;

    /**
     * SameSite attribute for cookies ("Lax", "Strict", or "None").
     * Defaults to "Lax" for local development; should be "None" for cross-site production deployments (e.g. Vercel -> Render).
     */
    private String sameSite = "Lax";

    public CookieProperties(boolean secure) {
        this.secure = secure;
        this.sameSite = "Lax";
    }

    /**
     * Returns whether the cookie must be marked Secure.
     * Enforces the browser requirement that SameSite=None cookies MUST always have Secure=true.
     */
    public boolean isSecure() {
        if ("None".equalsIgnoreCase(this.sameSite)) {
            return true;
        }
        return this.secure;
    }

    public void setSecure(boolean secure) {
        this.secure = secure;
    }

    public String getSameSite() {
        if (sameSite == null || sameSite.isBlank()) {
            return "Lax";
        }
        if ("None".equalsIgnoreCase(sameSite)) {
            return "None";
        }
        if ("Strict".equalsIgnoreCase(sameSite)) {
            return "Strict";
        }
        return "Lax";
    }

    public void setSameSite(String sameSite) {
        this.sameSite = sameSite;
    }
}

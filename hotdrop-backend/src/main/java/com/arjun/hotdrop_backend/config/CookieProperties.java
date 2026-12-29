package com.arjun.hotdrop_backend.config;

import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.cookie")
@NoArgsConstructor
@AllArgsConstructor
public class CookieProperties {

    private boolean secure = false;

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

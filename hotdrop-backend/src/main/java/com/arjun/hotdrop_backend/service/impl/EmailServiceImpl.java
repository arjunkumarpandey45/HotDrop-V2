package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.service.EmailService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class EmailServiceImpl implements EmailService {

    private final RestClient restClient;

    @Value("${brevo.api.key:${BREVO_API_KEY:${SMTP_PASS:}}}")
    private String brevoApiKey;

    @Value("${brevo.api.url:https://api.brevo.com/v3/smtp/email}")
    private String brevoApiUrl;

    @Value("${brevo.sender.name:HotDrop Support}")
    private String senderName;

    @Value("${brevo.sender.email:${BREVO_USER_EMAIL:${SMTP_USER:hotdrop1229@gmail.com}}}")
    private String senderEmail;

    @Value("${app.frontend-url:${FRONTEND_URL:https://hot-drop-v2-eight.vercel.app}}")
    private String frontendUrl;

    @Autowired
    public EmailServiceImpl(
            @Autowired(required = false) RestClient.Builder restClientBuilder,
            @Value("${brevo.api.url:https://api.brevo.com/v3/smtp/email}") String brevoApiUrl
    ) {
        this.brevoApiUrl = (brevoApiUrl != null && !brevoApiUrl.isBlank()) ? brevoApiUrl : "https://api.brevo.com/v3/smtp/email";
        RestClient.Builder builder = (restClientBuilder != null) ? restClientBuilder : RestClient.builder();
        this.restClient = builder.baseUrl(this.brevoApiUrl).build();
    }

    public EmailServiceImpl() {
        this(RestClient.builder(), "https://api.brevo.com/v3/smtp/email");
    }

    // Constructor for unit testing
    public EmailServiceImpl(RestClient restClient) {
        this.restClient = restClient;
        this.brevoApiUrl = "https://api.brevo.com/v3/smtp/email";
    }

    private String getResolvedApiKey() {
        if (brevoApiKey != null && !brevoApiKey.isBlank()) {
            return brevoApiKey.trim();
        }
        String envKey = System.getenv("BREVO_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        String smtpPass = System.getenv("SMTP_PASS");
        if (smtpPass != null && !smtpPass.isBlank()) {
            return smtpPass.trim();
        }
        return "";
    }

    private String getNormalizedFrontendUrl() {
        String url = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "https://hot-drop-v2-eight.vercel.app";
        if (url.endsWith("/")) {
            return url.substring(0, url.length() - 1);
        }
        return url;
    }

    private String buildVerificationUrl(String tokenOrUrl) {
        if (tokenOrUrl == null || tokenOrUrl.isBlank()) {
            return getNormalizedFrontendUrl() + "/auth/verify-email?token=";
        }
        String trimmed = tokenOrUrl.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return getNormalizedFrontendUrl() + "/auth/verify-email?token=" + trimmed;
    }

    private void dispatchBrevoEmail(String toEmail, String subject, String htmlContent) {
        String apiKey = getResolvedApiKey();
        if (apiKey.isBlank()) {
            log.error("Brevo API key is missing. Verify brevo.api.key, BREVO_API_KEY, or SMTP_PASS in environment variables.");
            throw new IllegalStateException("Brevo API Key is missing in environment variables.");
        }

        String recipient = (toEmail != null) ? toEmail.trim().toLowerCase() : "";
        String fromName = (senderName != null && !senderName.isBlank()) ? senderName.trim() : "HotDrop Support";
        String fromAddr = (senderEmail != null && !senderEmail.isBlank()) ? senderEmail.trim() : "hotdrop1229@gmail.com";

        log.info("Sending email via Brevo REST API to: {} with subject: '{}'", MaskUtils.maskEmail(recipient), subject);

        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", fromName, "email", fromAddr),
                "to", List.of(Map.of("email", recipient)),
                "subject", subject,
                "htmlContent", htmlContent
        );

        try {
            restClient.post()
                    .uri(brevoApiUrl)
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();

            log.info("Successfully sent email via Brevo REST API to: {}", MaskUtils.maskEmail(recipient));
        } catch (RestClientResponseException ex) {
            log.error("Brevo REST API error (HTTP {}) for recipient {}: {}",
                    ex.getStatusCode(), MaskUtils.maskEmail(recipient), ex.getResponseBodyAsString());
            throw new RuntimeException("Brevo API failed with status " + ex.getStatusCode() + ": " + ex.getResponseBodyAsString(), ex);
        } catch (Exception ex) {
            log.error("Unexpected error sending email via Brevo REST API to {}: {}",
                    MaskUtils.maskEmail(recipient), ex.getMessage(), ex);
            throw new RuntimeException("Failed to send email due to an external service error.", ex);
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendVerificationEmail(String toEmail, String nameOrToken, String linkOrName) {
        log.info("Sending verification email to: {}", MaskUtils.maskEmail(toEmail));

        // Dynamically resolve parameter positions for backward compatibility
        String name;
        String verificationUrl;
        if (linkOrName != null && (linkOrName.startsWith("http://") || linkOrName.startsWith("https://") || linkOrName.length() > 30)) {
            // (toEmail, name, verificationLinkOrToken)
            name = (nameOrToken != null && !nameOrToken.isBlank()) ? nameOrToken : "Developer";
            verificationUrl = buildVerificationUrl(linkOrName);
        } else if (nameOrToken != null && (nameOrToken.startsWith("http://") || nameOrToken.startsWith("https://") || nameOrToken.length() > 30)) {
            // (toEmail, tokenOrLink, name)
            name = (linkOrName != null && !linkOrName.isBlank()) ? linkOrName : "Developer";
            verificationUrl = buildVerificationUrl(nameOrToken);
        } else {
            name = (nameOrToken != null && !nameOrToken.isBlank()) ? nameOrToken : "Developer";
            verificationUrl = buildVerificationUrl(linkOrName);
        }

        String subject = "Verify your HotDrop Account 🚀";
        String htmlContent = String.format("""
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 12px; background-color: #ffffff;">
                    <h2 style="color: #2563eb; margin-top: 0;">Welcome to HotDrop! 🚀</h2>
                    <p style="font-size: 15px; color: #374151;">Hey %s,</p>
                    <p style="font-size: 14px; color: #4b5563;">Please click the button below to verify your developer profile and activate your account:</p>
                    <div style="text-align: center; margin: 30px 0;">
                        <a href="%s" style="background-color: #2563eb; color: #ffffff; padding: 12px 28px; text-decoration: none; border-radius: 8px; font-weight: bold; font-size: 14px; display: inline-block;">
                            Verify My Account
                        </a>
                    </div>
                    <p style="font-size: 12px; color: #6b7280; text-align: center;">This link will expire in 15 minutes.</p>
                    <hr style="border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;" />
                    <p style="font-size: 11px; color: #9ca3af; text-align: center;">&copy; 2026 HotDrop Devs</p>
                </div>
                """, name, verificationUrl);

        dispatchBrevoEmail(toEmail, subject, htmlContent);
    }

    @Async("taskExecutor")
    @Override
    public void sendOTP(String toEmail, String nameOrOtp, String otpOrName) {
        log.info("Sending verification code email to: {}", MaskUtils.maskEmail(toEmail));

        // Dynamically resolve parameter positions for backward compatibility
        String name;
        String otpCode;
        if (otpOrName != null && otpOrName.matches("\\d+")) {
            // (toEmail, name, otpCode)
            name = (nameOrOtp != null && !nameOrOtp.isBlank()) ? nameOrOtp : "Developer";
            otpCode = otpOrName;
        } else if (nameOrOtp != null && nameOrOtp.matches("\\d+")) {
            // (toEmail, otpCode, name)
            name = (otpOrName != null && !otpOrName.isBlank()) ? otpOrName : "Developer";
            otpCode = nameOrOtp;
        } else {
            name = (nameOrOtp != null && !nameOrOtp.isBlank()) ? nameOrOtp : "Developer";
            otpCode = (otpOrName != null) ? otpOrName : "";
        }

        String subject = "OTP Verification for Your HotDrop Account";
        String htmlContent = String.format("""
                <div style="font-family: Arial, sans-serif; max-width: 500px; margin: auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 12px; background-color: #ffffff;">
                    <h2 style="color: #2563eb; margin-top: 0; text-align: center;">HotDrop Verification</h2>
                    <p style="font-size: 15px; color: #374151;">Hey %s,</p>
                    <p style="font-size: 14px; color: #4b5563; text-align: center;">Use the verification code below to proceed with your request:</p>
                    <div style="margin: 25px 0; text-align: center;">
                        <span style="font-size: 32px; font-weight: bold; letter-spacing: 6px; color: #1e293b; background: #f3f4f6; padding: 12px 24px; border-radius: 8px; border: 1px dashed #cbd5e1; display: inline-block;">
                            %s
                        </span>
                    </div>
                    <p style="font-size: 12px; color: #ef4444; text-align: center; font-weight: 500;">Valid for 15 minutes. Do not share this code with anyone.</p>
                    <hr style="border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;" />
                    <p style="font-size: 11px; color: #9ca3af; text-align: center;">&copy; 2026 HotDrop Devs</p>
                </div>
                """, name, otpCode);

        dispatchBrevoEmail(toEmail, subject, htmlContent);
    }

    @Async("taskExecutor")
    @Override
    public void sendProjectDownAlert(String recipientEmail, String projectTitle, String projectUrl) {
        log.info("Sending project down email to: {} for project '{}'", MaskUtils.maskEmail(recipientEmail), projectTitle);
        String subject = "🚨 Action Required: Your HotDrop project is DOWN!";
        String content = String.format("""
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 20px; border: 1px solid #fee2e2; border-radius: 12px; background-color: #fffaf0;">
                    <h2 style="color: #dc2626; margin-top: 0;">⚠️ Project Health Alert</h2>
                    <p style="font-size: 14px; color: #374151;">Hey developer,</p>
                    <p style="font-size: 14px; color: #374151;">Our automated monitor detected that your project <strong>%s</strong> is unreachable or throwing bad HTTP status codes.</p>
                    <div style="background-color: #fef2f2; padding: 12px; border-radius: 8px; font-family: monospace; color: #991b1b; margin: 15px 0;">
                        Target URL: <a href="%s" style="color: #b91c1c;">%s</a>
                    </div>
                    <p style="font-size: 13px; color: #6b7280;">Please check your hosting deployment (Vercel, Render, Railway, etc.) and logs. We will automatically mark it back to Live once it starts responding!</p>
                    <hr style="border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;" />
                    <p style="font-size: 11px; color: #9ca3af;">Sent by HotDrop Autonomous Link Monitoring Engine</p>
                </div>
                """, projectTitle, projectUrl, projectUrl);

        dispatchBrevoEmail(recipientEmail, subject, content);
    }

    @Async("taskExecutor")
    @Override
    public void sendProjectUpAlert(String recipientEmail, String projectTitle, String projectUrl) {
        log.info("Sending project online email to: {} for project '{}'", MaskUtils.maskEmail(recipientEmail), projectTitle);
        String subject = "✅ Resolved: Your HotDrop project is LIVE!";
        String content = String.format("""
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 20px; border: 1px solid #d1fae5; border-radius: 12px; background-color: #f0fdf4;">
                    <h2 style="color: #059669; margin-top: 0;">✅ Project Restored!</h2>
                    <p style="font-size: 14px; color: #374151;">Good news!</p>
                    <p style="font-size: 14px; color: #374151;">Your project <strong>%s</strong> is now responding with valid HTTP 2xx/3xx statuses and has been restored to <strong>LIVE 🔥</strong> on the feed.</p>
                    <div style="background-color: #ecfdf5; padding: 12px; border-radius: 8px; font-family: monospace; color: #065f46; margin: 15px 0;">
                        Target URL: <a href="%s" style="color: #047857;">%s</a>
                    </div>
                    <hr style="border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;" />
                    <p style="font-size: 11px; color: #9ca3af;">Sent by HotDrop Autonomous Link Monitoring Engine</p>
                </div>
                """, projectTitle, projectUrl, projectUrl);

        dispatchBrevoEmail(recipientEmail, subject, content);
    }
}

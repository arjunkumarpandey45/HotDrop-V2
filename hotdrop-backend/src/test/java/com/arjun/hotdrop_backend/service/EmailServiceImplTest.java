package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.service.impl.EmailServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class EmailServiceImplTest {

    private static final String BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";
    private static final String TEST_API_KEY = "xkeysib-mock-test-key-123456";

    private MockRestServiceServer mockServer;
    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        emailService = new EmailServiceImpl(builder, BREVO_API_URL);

        ReflectionTestUtils.setField(emailService, "brevoApiKey", TEST_API_KEY);
        ReflectionTestUtils.setField(emailService, "senderName", "HotDrop Support");
        ReflectionTestUtils.setField(emailService, "senderEmail", "hotdrop1229@gmail.com");
        ReflectionTestUtils.setField(emailService, "frontendUrl", "https://hot-drop-v2-eight.vercel.app");
    }

    @Nested
    @DisplayName("Verification Email Tests")
    class VerificationEmailTests {

        @Test
        @DisplayName("Should successfully send verification email via Brevo REST API")
        void sendVerificationEmail_Success() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("api-key", TEST_API_KEY))
                    .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                    .andExpect(jsonPath("$.sender.email").value("hotdrop1229@gmail.com"))
                    .andExpect(jsonPath("$.to[0].email").value("dev@hotdrop.io"))
                    .andExpect(jsonPath("$.subject").value("Verify your HotDrop Account 🚀"))
                    .andExpect(jsonPath("$.htmlContent").isNotEmpty())
                    .andRespond(withSuccess("{\"messageId\":\"<12345@smtp-relay.brevo.com>\"}", MediaType.APPLICATION_JSON));

            emailService.sendVerificationEmail("dev@hotdrop.io", "Arjun", "https://hotdrop.io/verify?token=123");

            mockServer.verify();
        }

        @Test
        @DisplayName("Should throw RuntimeException when Brevo API returns 5xx error")
        void sendVerificationEmail_BrevoFails_ThrowsRuntimeException() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andRespond(withServerError());

            assertThatThrownBy(() -> emailService.sendVerificationEmail("dev@hotdrop.io", "Arjun", "https://hotdrop.io/verify?token=123"))
                    .isInstanceOf(RuntimeException.class);

            mockServer.verify();
        }
    }

    @Nested
    @DisplayName("OTP Email Tests")
    class OtpEmailTests {

        @Test
        @DisplayName("Should successfully send OTP verification email via Brevo REST API")
        void sendOTP_Success() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("api-key", TEST_API_KEY))
                    .andExpect(jsonPath("$.sender.email").value("hotdrop1229@gmail.com"))
                    .andExpect(jsonPath("$.to[0].email").value("dev@hotdrop.io"))
                    .andExpect(jsonPath("$.subject").value("OTP Verification for Your HotDrop Account"))
                    .andExpect(jsonPath("$.htmlContent").isNotEmpty())
                    .andRespond(withSuccess("{\"messageId\":\"<otp-12345@smtp-relay.brevo.com>\"}", MediaType.APPLICATION_JSON));

            emailService.sendOTP("dev@hotdrop.io", "Arjun", "654321");

            mockServer.verify();
        }

        @Test
        @DisplayName("Should throw RuntimeException when sending OTP fails")
        void sendOTP_BrevoFails_ThrowsRuntimeException() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andRespond(withServerError());

            assertThatThrownBy(() -> emailService.sendOTP("dev@hotdrop.io", "Arjun", "654321"))
                    .isInstanceOf(RuntimeException.class);

            mockServer.verify();
        }
    }

    @Nested
    @DisplayName("Project Alert Email Tests")
    class ProjectAlertEmailTests {

        @Test
        @DisplayName("Should successfully send project down alert via Brevo REST API")
        void sendProjectDownAlert_Success() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("api-key", TEST_API_KEY))
                    .andExpect(jsonPath("$.to[0].email").value("dev@hotdrop.io"))
                    .andExpect(jsonPath("$.subject").value("🚨 Action Required: Your HotDrop project is DOWN!"))
                    .andRespond(withSuccess("{\"messageId\":\"<alert-down-123>\"}", MediaType.APPLICATION_JSON));

            emailService.sendProjectDownAlert("dev@hotdrop.io", "My SaaS", "https://mysaas.com");

            mockServer.verify();
        }

        @Test
        @DisplayName("Should throw RuntimeException when sending project down alert fails")
        void sendProjectDownAlert_BrevoFails_ThrowsRuntimeException() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andRespond(withServerError());

            assertThatThrownBy(() -> emailService.sendProjectDownAlert("dev@hotdrop.io", "My SaaS", "https://mysaas.com"))
                    .isInstanceOf(RuntimeException.class);

            mockServer.verify();
        }

        @Test
        @DisplayName("Should successfully send project up alert via Brevo REST API")
        void sendProjectUpAlert_Success() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("api-key", TEST_API_KEY))
                    .andExpect(jsonPath("$.to[0].email").value("dev@hotdrop.io"))
                    .andExpect(jsonPath("$.subject").value("✅ Resolved: Your HotDrop project is LIVE!"))
                    .andRespond(withSuccess("{\"messageId\":\"<alert-up-123>\"}", MediaType.APPLICATION_JSON));

            emailService.sendProjectUpAlert("dev@hotdrop.io", "My SaaS", "https://mysaas.com");

            mockServer.verify();
        }

        @Test
        @DisplayName("Should throw RuntimeException when sending project up alert fails")
        void sendProjectUpAlert_BrevoFails_ThrowsRuntimeException() {
            mockServer.expect(requestTo(BREVO_API_URL))
                    .andRespond(withServerError());

            assertThatThrownBy(() -> emailService.sendProjectUpAlert("dev@hotdrop.io", "My SaaS", "https://mysaas.com"))
                    .isInstanceOf(RuntimeException.class);

            mockServer.verify();
        }
    }
}

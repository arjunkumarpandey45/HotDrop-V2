package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.security.ssrf.SafeHttpResponse;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpService;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import com.arjun.hotdrop_backend.service.impl.TechStackDetectorServiceImpl;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TechStackDetectorServiceImplTest {

    @Mock
    private UserAgentProvider userAgentProvider;

    @Mock
    private SafeOutboundHttpService safeOutboundHttpService;

    @Mock
    private UrlSecurityValidator urlSecurityValidator;

    @InjectMocks
    private TechStackDetectorServiceImpl techStackDetectorService;

    @Nested
    @DisplayName("URL Validation Tests")
    class UrlValidationTests {

        @Test
        @DisplayName("Should return empty set when url is null or blank")
        void detectTechStack_NullOrBlank_ReturnsEmptySet() {
            assertThat(techStackDetectorService.detectTechStack(null)).isEmpty();
            assertThat(techStackDetectorService.detectTechStack("")).isEmpty();
            assertThat(techStackDetectorService.detectTechStack("   ")).isEmpty();

            verifyNoInteractions(safeOutboundHttpService);
            verifyNoInteractions(urlSecurityValidator);
        }

        @Test
        @DisplayName("Should return empty set when url is rejected by UrlSecurityValidator")
        void detectTechStack_ProhibitedUrl_ReturnsEmptySet() {
            when(urlSecurityValidator.validate("http://127.0.0.1"))
                    .thenReturn(UrlValidationResult.invalid("Prohibited IPv4 loopback destination"));

            Set<String> tags = techStackDetectorService.detectTechStack("http://127.0.0.1");

            assertThat(tags).isEmpty();
            verify(urlSecurityValidator).validate("http://127.0.0.1");
            verifyNoInteractions(safeOutboundHttpService);
        }
    }

    @Nested
    @DisplayName("HTML and Header Detection Tests")
    class DetectionTests {

        @Test
        @DisplayName("Should detect Vercel, Next.js, React, JavaScript, and Tailwind CSS from HTML and headers")
        void detectTechStack_NextJsVercelTailwind_Success() {
            URI finalUri = URI.create("https://myapp.vercel.app");
            when(urlSecurityValidator.validate("https://myapp.vercel.app"))
                    .thenReturn(UrlValidationResult.valid(finalUri, List.of()));

            String html = "<html><head><script id='__NEXT_DATA__' type='application/json'>{}</script></head>" +
                    "<body><div class='flex items-center gap-4 bg-white'>Hello Next.js</div></body></html>";

            SafeHttpResponse mockResponse = new SafeHttpResponse(
                    200,
                    Map.of("server", "vercel", "x-vercel-id", "iad1::1234"),
                    Collections.emptyMap(),
                    html,
                    finalUri
            );
            when(safeOutboundHttpService.fetchHtmlResponse("https://myapp.vercel.app")).thenReturn(mockResponse);

            SafeHttpResponse mockProbeResponse = new SafeHttpResponse(
                    404,
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    "<html><body>Not Found</body></html>",
                    URI.create("https://myapp.vercel.app/__hotdrop_probe_404__")
            );
            when(safeOutboundHttpService.fetchProbeResponse("https://myapp.vercel.app/__hotdrop_probe_404__"))
                    .thenReturn(mockProbeResponse);

            Set<String> tags = techStackDetectorService.detectTechStack("myapp.vercel.app");

            assertThat(tags).contains("Vercel", "Next.js", "React", "JavaScript", "HTML", "Tailwind CSS");
        }

        @Test
        @DisplayName("Should detect Java and Spring Boot from cookies and probe page")
        void detectTechStack_SpringBootJava_Success() {
            URI finalUri = URI.create("https://springapp.com");
            when(urlSecurityValidator.validate("https://springapp.com"))
                    .thenReturn(UrlValidationResult.valid(finalUri, List.of()));

            String html = "<html><body><h1>My App</h1></body></html>";
            SafeHttpResponse mockResponse = new SafeHttpResponse(
                    200,
                    Map.of("server", "tomcat"),
                    Map.of("jsessionid", "12345ABC"),
                    html,
                    finalUri
            );
            when(safeOutboundHttpService.fetchHtmlResponse("https://springapp.com")).thenReturn(mockResponse);

            SafeHttpResponse mockProbeResponse = new SafeHttpResponse(
                    404,
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    "<html><body>Whitelabel Error Page This application has no explicit mapping</body></html>",
                    URI.create("https://springapp.com/__hotdrop_probe_404__")
            );
            when(safeOutboundHttpService.fetchProbeResponse("https://springapp.com/__hotdrop_probe_404__"))
                    .thenReturn(mockProbeResponse);

            Set<String> tags = techStackDetectorService.detectTechStack("https://springapp.com");

            assertThat(tags).contains("Java", "Spring Boot");
        }

        @Test
        @DisplayName("Should handle network exception gracefully and return empty set")
        void detectTechStack_NetworkException_HandledGracefully() {
            when(urlSecurityValidator.validate("https://unreachable-site.xyz"))
                    .thenReturn(UrlValidationResult.valid(URI.create("https://unreachable-site.xyz"), List.of()));
            when(safeOutboundHttpService.fetchHtmlResponse("https://unreachable-site.xyz")).thenReturn(null);

            Set<String> tags = techStackDetectorService.detectTechStack("https://unreachable-site.xyz");

            assertThat(tags).isEmpty();
        }
    }
}

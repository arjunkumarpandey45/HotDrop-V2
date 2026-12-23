package com.arjun.hotdrop_backend.filter;

import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CsrfProtectionFilterTest {

    private CsrfProtectionFilter filter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        CookieProperties cookieProperties = new CookieProperties(true, "None");
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        filter = new CsrfProtectionFilter(
                cookieProperties,
                new ErrorMapper(),
                objectMapper,
                "https://hot-drop-v2-eight.vercel.app,http://localhost:5173"
        );
        filterChain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("GET /auth/csrf issues XSRF-TOKEN cookie and X-CSRF-Token header")
    void getCsrf_IssuesCookieAndHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/auth/csrf");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        String headerToken = response.getHeader(CsrfProtectionFilter.CSRF_RESPONSE_HEADER_NAME);
        assertThat(headerToken).isNotBlank();
        String setCookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains("XSRF-TOKEN=" + headerToken)
                .contains("SameSite=None")
                .contains("Secure");
    }

    @Test
    @DisplayName("POST /auth/refresh without CSRF header is rejected with 403")
    void postRefresh_MissingCsrfHeader_Returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/refresh");
        request.addHeader(HttpHeaders.ORIGIN, "https://hot-drop-v2-eight.vercel.app");
        request.setCookies(
                new Cookie("refreshToken", "refresh-123"),
                new Cookie("XSRF-TOKEN", "csrf-secret")
        );
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("CSRF token missing or invalid");
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("POST /auth/refresh from untrusted Origin is rejected with 403 even with matching token")
    void postRefresh_UntrustedOrigin_Returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/refresh");
        request.addHeader(HttpHeaders.ORIGIN, "https://evil-attacker.com");
        request.addHeader(CsrfProtectionFilter.CSRF_HEADER_NAME, "csrf-secret");
        request.setCookies(
                new Cookie("refreshToken", "refresh-123"),
                new Cookie("XSRF-TOKEN", "csrf-secret")
        );
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("untrusted origin");
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("POST /auth/refresh with Origin: null is rejected with 403")
    void postRefresh_NullOrigin_Returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/refresh");
        request.addHeader(HttpHeaders.ORIGIN, "null");
        request.addHeader(CsrfProtectionFilter.CSRF_HEADER_NAME, "csrf-secret");
        request.setCookies(new Cookie("XSRF-TOKEN", "csrf-secret"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("POST /auth/refresh from trusted Vercel origin with matching double-submit token succeeds")
    void postRefresh_TrustedVercelOriginAndMatchingToken_Proceeds() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/refresh");
        request.addHeader(HttpHeaders.ORIGIN, "https://hot-drop-v2-eight.vercel.app");
        request.addHeader(CsrfProtectionFilter.CSRF_HEADER_NAME, "csrf-secret");
        request.setCookies(
                new Cookie("refreshToken", "refresh-123"),
                new Cookie("XSRF-TOKEN", "csrf-secret")
        );
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Pure Bearer API client without auth cookies bypasses double-submit CSRF check")
    void postMutation_BearerOnlyClient_Proceeds() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/change-password");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer jwt-access-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
    }
}

package com.arjun.hotdrop_backend.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class CookiePropertiesTest {

    @Configuration
    @EnableConfigurationProperties(CookieProperties.class)
    static class TestConfig {}

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class);

    @Test
    @DisplayName("Should bind app.cookie defaults (secure=false, sameSite=Lax) when unset")
    void testCookieProperties_DefaultValues() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(CookieProperties.class);
            CookieProperties properties = context.getBean(CookieProperties.class);
            assertThat(properties.isSecure()).isFalse();
            assertThat(properties.getSameSite()).isEqualTo("Lax");
        });
    }

    @Test
    @DisplayName("Should bind app.cookie.secure=true and app.cookie.same-site=Lax from environment properties")
    void testCookieProperties_ConfiguredTrueAndLax() {
        contextRunner
                .withPropertyValues("app.cookie.secure=true", "app.cookie.same-site=Lax")
                .run(context -> {
                    assertThat(context).hasSingleBean(CookieProperties.class);
                    CookieProperties properties = context.getBean(CookieProperties.class);
                    assertThat(properties.isSecure()).isTrue();
                    assertThat(properties.getSameSite()).isEqualTo("Lax");
                });
    }

    @Test
    @DisplayName("Should bind app.cookie.same-site=None and enforce isSecure=true for production cross-site")
    void testCookieProperties_ConfiguredSameSiteNone_EnforcesSecureTrue() {
        contextRunner
                .withPropertyValues("app.cookie.same-site=None", "app.cookie.secure=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(CookieProperties.class);
                    CookieProperties properties = context.getBean(CookieProperties.class);
                    assertThat(properties.getSameSite()).isEqualTo("None");
                    assertThat(properties.isSecure()).isTrue();
                });
    }

    @Test
    @DisplayName("Should bind app.cookie.same-site=Strict with secure=false")
    void testCookieProperties_ConfiguredStrictAndFalse() {
        contextRunner
                .withPropertyValues("app.cookie.same-site=Strict", "app.cookie.secure=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(CookieProperties.class);
                    CookieProperties properties = context.getBean(CookieProperties.class);
                    assertThat(properties.getSameSite()).isEqualTo("Strict");
                    assertThat(properties.isSecure()).isFalse();
                });
    }

    @Test
    @DisplayName("Direct getter, setter, and normalization verification")
    void testGetterAndSetter() {
        CookieProperties properties = new CookieProperties();
        assertThat(properties.isSecure()).isFalse();
        assertThat(properties.getSameSite()).isEqualTo("Lax");

        properties.setSecure(true);
        assertThat(properties.isSecure()).isTrue();

        properties.setSecure(false);
        assertThat(properties.isSecure()).isFalse();

        properties.setSameSite("None");
        assertThat(properties.getSameSite()).isEqualTo("None");
        assertThat(properties.isSecure()).isTrue();

        properties.setSameSite("none");
        assertThat(properties.getSameSite()).isEqualTo("None");
        assertThat(properties.isSecure()).isTrue();

        properties.setSameSite("Lax");
        assertThat(properties.getSameSite()).isEqualTo("Lax");
        assertThat(properties.isSecure()).isFalse();

        properties.setSameSite(null);
        assertThat(properties.getSameSite()).isEqualTo("Lax");

        properties.setSameSite("");
        assertThat(properties.getSameSite()).isEqualTo("Lax");

        CookieProperties oneArg = new CookieProperties(true);
        assertThat(oneArg.isSecure()).isTrue();
        assertThat(oneArg.getSameSite()).isEqualTo("Lax");

        CookieProperties twoArgs = new CookieProperties(false, "None");
        assertThat(twoArgs.getSameSite()).isEqualTo("None");
        assertThat(twoArgs.isSecure()).isTrue();
    }

    @Test
    @DisplayName("CookieUtils.resolveIsSecure applies one consistent rule across cookie properties and request scheme")
    void testResolveIsSecureConsistency() {
        org.springframework.mock.web.MockHttpServletRequest httpReq = new org.springframework.mock.web.MockHttpServletRequest();
        httpReq.setSecure(false);
        org.springframework.mock.web.MockHttpServletRequest httpsReq = new org.springframework.mock.web.MockHttpServletRequest();
        httpsReq.setSecure(true);

        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(new CookieProperties(false, "Lax"), httpReq)).isFalse();
        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(new CookieProperties(false, "Lax"), httpsReq)).isTrue();
        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(new CookieProperties(true, "Lax"), httpReq)).isTrue();
        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(new CookieProperties(false, "None"), httpReq)).isTrue();
        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(null, httpReq)).isFalse();
        assertThat(com.arjun.hotdrop_backend.utils.CookieUtils.resolveIsSecure(null, httpsReq)).isTrue();
    }
}

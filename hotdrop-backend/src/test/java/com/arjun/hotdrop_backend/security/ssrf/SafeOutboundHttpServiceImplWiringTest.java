package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.config.HttpClientConfig;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.lang.reflect.Constructor;
import java.net.http.HttpClient;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class SafeOutboundHttpServiceImplWiringTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    HttpClientConfig.class,
                    SystemDnsResolver.class,
                    UrlSecurityValidator.class,
                    UserAgentProvider.class,
                    SafeOutboundHttpServiceImpl.class
            );

    @Test
    @DisplayName("Spring ApplicationContext should successfully instantiate and autowire SafeOutboundHttpServiceImpl")
    void shouldSuccessfullyInstantiateAndWireSafeOutboundHttpService() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SafeOutboundHttpService.class);
            assertThat(context).hasSingleBean(SafeOutboundHttpServiceImpl.class);
            assertThat(context).hasSingleBean(HttpClient.class);
            assertThat(context).hasSingleBean(UrlSecurityValidator.class);
            assertThat(context).hasSingleBean(UserAgentProvider.class);

            SafeOutboundHttpService service = context.getBean(SafeOutboundHttpService.class);
            assertThat(service).isNotNull();

            HttpClient httpClient = context.getBean(HttpClient.class);
            assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
            assertThat(httpClient.connectTimeout()).contains(Duration.ofSeconds(5));
        });
    }

    @Test
    @DisplayName("SafeOutboundHttpServiceImpl should have exactly one public constructor with required dependencies")
    void shouldHaveSinglePublicConstructor() {
        Constructor<?>[] constructors = SafeOutboundHttpServiceImpl.class.getConstructors();
        assertThat(constructors).hasSize(1);

        Constructor<?> ctor = constructors[0];
        Class<?>[] paramTypes = ctor.getParameterTypes();
        assertThat(paramTypes).containsExactly(
                UrlSecurityValidator.class,
                UserAgentProvider.class,
                HttpClient.class
        );
    }

    @Test
    @DisplayName("Constructor should enforce non-null arguments")
    void constructorShouldEnforceNonNullArguments() {
        UrlSecurityValidator validator = mock(UrlSecurityValidator.class);
        UserAgentProvider userAgentProvider = mock(UserAgentProvider.class);
        HttpClient httpClient = mock(HttpClient.class);

        assertThatThrownBy(() -> new SafeOutboundHttpServiceImpl(null, userAgentProvider, httpClient))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("UrlSecurityValidator must not be null");

        assertThatThrownBy(() -> new SafeOutboundHttpServiceImpl(validator, null, httpClient))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("UserAgentProvider must not be null");

        assertThatThrownBy(() -> new SafeOutboundHttpServiceImpl(validator, userAgentProvider, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("HttpClient must not be null");

        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, httpClient);
        assertThat(service).isNotNull();
    }
}

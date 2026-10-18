package com.arjun.hotdrop_backend.security.ssrf;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;

class UrlSecurityValidatorTest {

    private DnsResolver mockDnsResolver;
    private UrlSecurityValidator validator;

    @BeforeEach
    void setUp() {
        mockDnsResolver = host -> {
            // Default mock DNS: resolve mock public domains to public IP
            if (host.contains("public") || host.contains("example.com") || host.contains("google.com")
                    || host.contains("wikipedia.org") || host.contains("xn--")) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})};
            }
            if (host.equals("evil-private.com")) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{10, 0, 0, 1})};
            }
            if (host.equals("evil-loopback.com")) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{127, 0, 0, 1})};
            }
            if (host.equals("evil-mixed.com")) {
                return new InetAddress[]{
                        InetAddress.getByAddress("evil-mixed.com", new byte[]{93, (byte) 184, (byte) 216, 34}),
                        InetAddress.getByAddress("evil-mixed.com", new byte[]{127, 0, 0, 1})
                };
            }
            if (host.equals("evil-metadata.com")) {
                return new InetAddress[]{InetAddress.getByAddress(host, new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254})};
            }
            throw new UnknownHostException("Unknown host in mock resolver: " + host);
        };
        validator = new UrlSecurityValidator(mockDnsResolver);
    }

    @Nested
    @DisplayName("Category A: Valid Destinations")
    class ValidDestinationsTests {

        @Test
        @DisplayName("Public HTTP URL should be valid")
        void validate_PublicHttpUrl_Valid() {
            UrlValidationResult result = validator.validate("http://example.com");
            assertThat(result.isValid()).isTrue();
            assertThat(result.safeUri()).hasToString("http://example.com");
            assertThat(result.errorMessage()).isNull();
            assertThat(result.resolvedAddresses()).isNotEmpty();
        }

        @Test
        @DisplayName("Public HTTPS URL with path and query parameters should be valid")
        void validate_PublicHttpsUrlWithPathAndQuery_Valid() {
            UrlValidationResult result = validator.validate("https://example.com/api/v1/resource?id=123&status=active#section");
            assertThat(result.isValid()).isTrue();
            assertThat(result.safeUri()).isNotNull();
            assertThat(result.errorMessage()).isNull();
        }

        @Test
        @DisplayName("Hostname with mixed casing should be normalized and accepted")
        void validate_MixedCasingHostname_Valid() {
            UrlValidationResult result = validator.validate("hTtPs://ExAmPlE.cOm/TeSt");
            assertThat(result.isValid()).isTrue();
            assertThat(result.safeUri().getHost()).isEqualTo("ExAmPlE.cOm");
            assertThat(result.errorMessage()).isNull();
        }

        @Test
        @DisplayName("Public URL with custom port should be valid")
        void validate_PublicUrlCustomPort_Valid() {
            UrlValidationResult result = validator.validate("https://example.com:8443/app");
            assertThat(result.isValid()).isTrue();
            assertThat(result.safeUri().getPort()).isEqualTo(8443);
        }

        @Test
        @DisplayName("Valid public IP literal should be valid")
        void validate_PublicIpLiteral_Valid() {
            // 93.184.216.34 is example.com public IP
            UrlValidationResult result = validator.validate("http://93.184.216.34:8080/index.html");
            assertThat(result.isValid()).isTrue();
            assertThat(result.errorMessage()).isNull();
        }

        @Test
        @DisplayName("Valid internationalized domain name (IDN / punycode) should be valid")
        void validate_IdnDomain_Valid() {
            UrlValidationResult result = validator.validate("https://xn--m-1ha.example.com");
            assertThat(result.isValid()).isTrue();
            assertThat(result.errorMessage()).isNull();
        }
    }

    @Nested
    @DisplayName("Category B: Invalid Destinations - Localhost and Private IPs")
    class InvalidDestinationsPrivateIpsTests {

        @ParameterizedTest(name = "Loopback / Localhost destination: {0}")
        @ValueSource(strings = {
                "http://localhost",
                "http://localhost:8080",
                "http://sub.localhost",
                "http://app.sub.localhost:3000",
                "http://127.0.0.1",
                "http://127.0.0.1:8080",
                "http://127.0.0.2",
                "http://127.255.255.255",
                "http://[::1]",
                "http://[::1]:8080"
        })
        void validate_LocalhostAndLoopback_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }

        @ParameterizedTest(name = "Private IPv4 destination: {0}")
        @ValueSource(strings = {
                "http://10.0.0.1",
                "http://10.255.255.255:8080",
                "http://172.16.0.1",
                "http://172.31.255.255",
                "http://192.168.0.1",
                "http://192.168.1.1:9090",
                "http://192.168.254.254"
        })
        void validate_PrivateIpv4_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }

        @ParameterizedTest(name = "Link-Local and Cloud Metadata: {0}")
        @ValueSource(strings = {
                "http://169.254.169.254",
                "http://169.254.169.254/latest/meta-data/",
                "http://169.254.0.1",
                "http://metadata.google.internal",
                "http://instance-data"
        })
        void validate_LinkLocalAndCloudMetadata_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }

        @ParameterizedTest(name = "IPv6 Private and Link-Local: {0}")
        @ValueSource(strings = {
                "http://[fc00::1]",
                "http://[fd00::1]:8080",
                "http://[fd12:3456:789a::1]",
                "http://[fe80::1]",
                "http://[fe80::dead:beef]",
                "http://[ff02::1]"
        })
        void validate_Ipv6PrivateAndLinkLocal_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }

        @ParameterizedTest(name = "IPv4-mapped IPv6 address: {0}")
        @ValueSource(strings = {
                "http://[::ffff:127.0.0.1]",
                "http://[::ffff:10.0.0.1]",
                "http://[::ffff:192.168.1.1]",
                "http://[::ffff:169.254.169.254]",
                "http://[::ffff:172.16.0.1]"
        })
        void validate_Ipv4MappedIpv6_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }
    }

    @Nested
    @DisplayName("Category B: DNS Resolution & Spoofing Defense")
    class DnsResolutionTests {

        @Test
        @DisplayName("Public-looking hostname resolving to private IP should be rejected")
        void validate_HostnameResolvesToPrivateIp_Rejected() {
            UrlValidationResult result = validator.validate("http://evil-private.com");
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("prohibited destination IP");
        }

        @Test
        @DisplayName("Public-looking hostname resolving to loopback IP should be rejected")
        void validate_HostnameResolvesToLoopback_Rejected() {
            UrlValidationResult result = validator.validate("http://evil-loopback.com");
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("prohibited destination IP");
        }

        @Test
        @DisplayName("Hostname with mixed public and private DNS answers must be rejected")
        void validate_MixedDnsAnswers_Rejected() {
            UrlValidationResult result = validator.validate("http://evil-mixed.com");
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("prohibited destination IP");
        }

        @Test
        @DisplayName("Hostname resolving to cloud metadata must be rejected")
        void validate_HostnameResolvesToMetadata_Rejected() {
            UrlValidationResult result = validator.validate("http://evil-metadata.com");
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("prohibited destination IP");
        }

        @Test
        @DisplayName("Unresolvable hostname must be rejected")
        void validate_UnresolvableHostname_Rejected() {
            UrlValidationResult result = validator.validate("http://nonexistent-domain-99999.com");
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("could not be resolved");
        }
    }

    @Nested
    @DisplayName("Category B: Schemes, Credentials, Ports, and Malformed URLs")
    class MalformedAndProhibitedUrlTests {

        @ParameterizedTest(name = "Unsupported scheme: {0}")
        @ValueSource(strings = {
                "file:///etc/passwd",
                "file:///C:/Windows/win.ini",
                "ftp://example.com/file.txt",
                "gopher://example.com:70/",
                "data:text/html,Hello",
                "javascript:alert(1)",
                "ldap://example.com/cn=root",
                "jar:file:/app.jar!/BOOT-INF/classes/"
        })
        void validate_UnsupportedSchemes_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("Unsupported scheme");
        }

        @ParameterizedTest(name = "Embedded credentials: {0}")
        @ValueSource(strings = {
                "http://admin:secret@example.com",
                "https://user@example.com",
                "http://user:password@127.0.0.1:8080"
        })
        void validate_EmbeddedCredentials_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("embedded credentials");
        }

        @ParameterizedTest(name = "Invalid ports: {0}")
        @ValueSource(strings = {
                "http://example.com:0",
                "http://example.com:70000",
                "http://example.com:-10"
        })
        void validate_InvalidPorts_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).isNotBlank();
        }

        @ParameterizedTest(name = "Malformed authority and parser bypass characters: {0}")
        @ValueSource(strings = {
                "http://example.com\\@127.0.0.1",
                "http://example.com/\\127.0.0.1",
                "http://example.com\t/admin"
        })
        void validate_MalformedAuthority_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
        }

        @ParameterizedTest(name = "Internal single-label hostnames: {0}")
        @ValueSource(strings = {
                "http://router",
                "http://printer",
                "http://database:5432",
                "http://redis:6379",
                "http://backend"
        })
        void validate_SingleLabelHostnames_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("Single-label internal hostnames");
        }

        @ParameterizedTest(name = "Forbidden internal TLDs: {0}")
        @ValueSource(strings = {
                "http://service.local",
                "http://api.internal",
                "http://vault.corp",
                "http://server.lan",
                "http://test.home",
                "http://site.onion"
        })
        void validate_ForbiddenInternalTlds_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
            assertThat(result.errorMessage()).contains("Prohibited internal TLD");
        }

        @ParameterizedTest(name = "Alternate IP representations: {0}")
        @ValueSource(strings = {
                "http://0177.0.0.1",
                "http://127.0.0.01",
                "http://0x7f000001",
                "http://2130706433"
        })
        void validate_AlternateIpRepresentations_Rejected(String url) {
            UrlValidationResult result = validator.validate(url);
            assertThat(result.isValid()).isFalse();
        }
    }
}

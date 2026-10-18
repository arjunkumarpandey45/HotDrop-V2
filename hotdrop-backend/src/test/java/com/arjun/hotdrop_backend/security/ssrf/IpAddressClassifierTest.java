package com.arjun.hotdrop_backend.security.ssrf;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("IpAddressClassifier Specification Tests")
class IpAddressClassifierTest {

    @Test
    @DisplayName("Null address should be prohibited")
    void isProhibited_Null_True() {
        assertThat(IpAddressClassifier.isProhibited(null)).isTrue();
    }

    @Nested
    @DisplayName("IPv4 Prohibited Ranges (RFC 6890 / IANA Special-Purpose)")
    class Ipv4ProhibitedRangesTests {

        @ParameterizedTest(name = "IPv4 Loopback (127.0.0.0/8, RFC 1122): {0}")
        @ValueSource(strings = {
                "127.0.0.1",
                "127.0.0.2",
                "127.1.2.3",
                "127.255.255.255"
        })
        void ipv4_Loopback_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Current Network / Unspecified (0.0.0.0/8, RFC 1122): {0}")
        @ValueSource(strings = {
                "0.0.0.0",
                "0.0.0.1",
                "0.255.255.255"
        })
        void ipv4_CurrentNetwork_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Private 10.0.0.0/8 (RFC 1918): {0}")
        @ValueSource(strings = {
                "10.0.0.1",
                "10.10.10.10",
                "10.255.255.255"
        })
        void ipv4_Private10_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Private 172.16.0.0/12 (RFC 1918): {0}")
        @ValueSource(strings = {
                "172.16.0.1",
                "172.20.1.1",
                "172.31.255.255"
        })
        void ipv4_Private172_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Private 192.168.0.0/16 (RFC 1918): {0}")
        @ValueSource(strings = {
                "192.168.0.1",
                "192.168.1.1",
                "192.168.254.254",
                "192.168.255.255"
        })
        void ipv4_Private192_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Link-Local & Cloud Metadata (169.254.0.0/16, RFC 3927): {0}")
        @ValueSource(strings = {
                "169.254.0.1",
                "169.254.169.254",
                "169.254.255.255"
        })
        void ipv4_LinkLocal_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Carrier-Grade NAT (100.64.0.0/10, RFC 6598): {0}")
        @ValueSource(strings = {
                "100.64.0.1",
                "100.100.1.1",
                "100.127.255.255"
        })
        void ipv4_SharedAddressSpace_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Documentation & Benchmarking (RFC 5737, RFC 2544): {0}")
        @ValueSource(strings = {
                "192.0.2.1",       // TEST-NET-1
                "198.51.100.1",    // TEST-NET-2
                "203.0.113.1",     // TEST-NET-3
                "198.18.0.1",      // Benchmark
                "198.19.255.255"   // Benchmark
        })
        void ipv4_DocumentationAndBenchmark_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4 Multicast & Reserved (RFC 5771, RFC 1112, RFC 919): {0}")
        @ValueSource(strings = {
                "224.0.0.1",       // Multicast
                "239.255.255.255", // Multicast
                "240.0.0.1",       // Reserved
                "250.1.2.3",       // Reserved
                "255.255.255.255"  // Broadcast
        })
        void ipv4_MulticastAndReserved_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }
    }

    @Nested
    @DisplayName("IPv6 Prohibited Ranges (RFC 6890 / IANA Special-Purpose)")
    class Ipv6ProhibitedRangesTests {

        @ParameterizedTest(name = "IPv6 Loopback and Unspecified (RFC 4291): {0}")
        @ValueSource(strings = {
                "::",
                "::1"
        })
        void ipv6_LoopbackAndUnspecified_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Unique Local Address ULA fc00::/7 (RFC 4193): {0}")
        @ValueSource(strings = {
                "fc00::1",
                "fd00::1",
                "fd12:3456:789a:1::1",
                "fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff"
        })
        void ipv6_Ula_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Link-Local fe80::/10 (RFC 4291): {0}")
        @ValueSource(strings = {
                "fe80::1",
                "fe80::dead:beef",
                "febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff"
        })
        void ipv6_LinkLocal_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Multicast ff00::/8 (RFC 4291): {0}")
        @ValueSource(strings = {
                "ff01::1",
                "ff02::1",
                "ff05::2"
        })
        void ipv6_Multicast_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Site-Local fec0::/10 (RFC 3879 - deprecated): {0}")
        @ValueSource(strings = {
                "fec0::1",
                "feef:ffff:ffff:ffff:ffff:ffff:ffff:ffff"
        })
        void ipv6_SiteLocal_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Discard, Documentation & Benchmarking (RFC 6666, RFC 3849, RFC 5180): {0}")
        @ValueSource(strings = {
                "100::1",
                "2001:db8::1",
                "2001:db8:ffff:ffff:ffff:ffff:ffff:ffff",
                "2001:2::1"
        })
        void ipv6_DiscardDocBenchmark_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv6 Transition & Translation Special Prefixes: {0}")
        @ValueSource(strings = {
                "2001:0000::1",       // Teredo tunneling (RFC 4380)
                "2001:20::1",         // ORCHIDv2 (RFC 7343)
                "64:ff9b:1::1"        // Local-Use NAT64 (RFC 8215)
        })
        void ipv6_TransitionPrefixes_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4-Mapped IPv6 pointing to prohibited IPv4: {0}")
        @ValueSource(strings = {
                "::ffff:127.0.0.1",
                "::ffff:10.0.0.1",
                "::ffff:172.16.0.1",
                "::ffff:192.168.1.1",
                "::ffff:169.254.169.254"
        })
        void ipv4MappedIpv6_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "IPv4-Compatible IPv6 pointing to prohibited IPv4: {0}")
        @ValueSource(strings = {
                "::127.0.0.1",
                "::10.0.0.1",
                "::192.168.0.1"
        })
        void ipv4CompatibleIpv6_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }

        @ParameterizedTest(name = "6to4 prefix (2002::/16) pointing to prohibited IPv4: {0}")
        @ValueSource(strings = {
                "2002:7f00:0001::",     // 127.0.0.1 embedded
                "2002:0a00:0001::",     // 10.0.0.1 embedded
                "2002:a9fe:a9fe::"      // 169.254.169.254 embedded
        })
        void ipv6_6to4ProhibitedIpv4_Prohibited(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isTrue();
        }
    }

    @Nested
    @DisplayName("Legitimate Public IP Addresses")
    class PublicAddressTests {

        @ParameterizedTest(name = "Public IPv4 Destination: {0}")
        @ValueSource(strings = {
                "93.184.216.34",  // example.com
                "8.8.8.8",        // Google DNS
                "1.1.1.1",        // Cloudflare DNS
                "140.82.121.4",   // GitHub
                "151.101.1.140",  // Fastly CDN
                "104.244.42.1"    // Twitter/X
        })
        void publicIpv4_Allowed(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isFalse();
        }

        @ParameterizedTest(name = "Public IPv6 Destination: {0}")
        @ValueSource(strings = {
                "2606:2800:220:1:248:1893:25c8:1946", // example.com
                "2001:4860:4860::8888",               // Google DNS
                "2606:4700:4700::1111",               // Cloudflare DNS
                "2607:f8b0:4005:805::200e"            // Google
        })
        void publicIpv6_Allowed(String ip) throws UnknownHostException {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(IpAddressClassifier.isProhibited(addr)).isFalse();
        }
    }
}

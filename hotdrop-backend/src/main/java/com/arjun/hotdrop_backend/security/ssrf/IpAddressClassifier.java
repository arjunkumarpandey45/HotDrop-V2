package com.arjun.hotdrop_backend.security.ssrf;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Utility for classifying IP addresses and identifying private, loopback,
 * link-local, multicast, reserved, and non-public IP ranges for both IPv4 and IPv6.
 */
public final class IpAddressClassifier {

    private IpAddressClassifier() {
    }

    /**
     * Checks if the given InetAddress is in a prohibited or non-public address range.
     *
     * @param address the IP address to check
     * @return true if the address is private, loopback, link-local, multicast, reserved, or otherwise prohibited
     */
    public static boolean isProhibited(InetAddress address) {
        if (address == null) {
            return true;
        }

        // Standard Java classifications
        if (address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        if (address instanceof Inet4Address inet4) {
            return isProhibitedIpv4(inet4.getAddress());
        } else if (address instanceof Inet6Address inet6) {
            return isProhibitedIpv6(inet6);
        }

        return true;
    }

    /**
     * Checks if a 4-byte IPv4 address is in a prohibited range.
     */
    public static boolean isProhibitedIpv4(byte[] b) {
        if (b == null || b.length != 4) {
            return true;
        }

        int b0 = b[0] & 0xFF;
        int b1 = b[1] & 0xFF;
        int b2 = b[2] & 0xFF;
        int b3 = b[3] & 0xFF;

        // 0.0.0.0/8 - Current network ("this" host/network, RFC 1122)
        if (b0 == 0) {
            return true;
        }

        // 10.0.0.0/8 - Private-use network (RFC 1918)
        if (b0 == 10) {
            return true;
        }

        // 100.64.0.0/10 - Shared address space / Carrier-grade NAT (RFC 6598: 100.64.0.0 - 100.127.255.255)
        if (b0 == 100 && (b1 & 0xC0) == 64) {
            return true;
        }

        // 127.0.0.0/8 - Loopback (RFC 1122)
        if (b0 == 127) {
            return true;
        }

        // 169.254.0.0/16 - Link-local (RFC 3927, includes cloud metadata 169.254.169.254)
        if (b0 == 169 && b1 == 254) {
            return true;
        }

        // 172.16.0.0/12 - Private-use network (RFC 1918: 172.16.0.0 - 172.31.255.255)
        if (b0 == 172 && (b1 >= 16 && b1 <= 31)) {
            return true;
        }

        // 192.0.0.0/24 - IETF Protocol Assignments (RFC 6890)
        if (b0 == 192 && b1 == 0 && b2 == 0) {
            return true;
        }

        // 192.0.2.0/24 - TEST-NET-1 for documentation (RFC 5737)
        if (b0 == 192 && b1 == 0 && b2 == 2) {
            return true;
        }

        // 192.88.99.0/24 - 6to4 relay anycast (RFC 7526)
        if (b0 == 192 && b1 == 88 && b2 == 99) {
            return true;
        }

        // 192.168.0.0/16 - Private-use network (RFC 1918)
        if (b0 == 192 && b1 == 168) {
            return true;
        }

        // 198.18.0.0/15 - Network interconnect device benchmark (RFC 2544: 198.18.0.0 - 198.19.255.255)
        if (b0 == 198 && (b1 == 18 || b1 == 19)) {
            return true;
        }

        // 198.51.100.0/24 - TEST-NET-2 for documentation (RFC 5737)
        if (b0 == 198 && b1 == 51 && b2 == 100) {
            return true;
        }

        // 203.0.113.0/24 - TEST-NET-3 for documentation (RFC 5737)
        if (b0 == 203 && b1 == 0 && b2 == 113) {
            return true;
        }

        // 224.0.0.0/4 - Multicast (RFC 5771: 224.0.0.0 - 239.255.255.255)
        if ((b0 & 0xF0) == 224) {
            return true;
        }

        // 240.0.0.0/4 - Reserved for future use (RFC 1112: 240.0.0.0 - 255.255.255.254)
        if ((b0 & 0xF0) == 240) {
            return true;
        }

        // 255.255.255.255 - Limited broadcast (RFC 919)
        return b0 == 255 && b1 == 255 && b2 == 255 && b3 == 255;
    }

    /**
     * Checks if a 16-byte IPv6 address is in a prohibited range.
     */
    public static boolean isProhibitedIpv6(Inet6Address inet6) {
        byte[] b = inet6.getAddress();
        if (b == null || b.length != 16) {
            return true;
        }

        // Unspecified (::/128)
        boolean allZeros = true;
        for (byte x : b) {
            if (x != 0) {
                allZeros = false;
                break;
            }
        }
        if (allZeros) {
            return true;
        }

        // Loopback (::1/128)
        boolean isLoopback = true;
        for (int i = 0; i < 15; i++) {
            if (b[i] != 0) {
                isLoopback = false;
                break;
            }
        }
        if (isLoopback && b[15] == 1) {
            return true;
        }

        // IPv4-mapped IPv6 address (::ffff:0:0/96)
        // First 10 bytes are 0x00, bytes 10 and 11 are 0xFF
        boolean isMapped = true;
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                isMapped = false;
                break;
            }
        }
        if (isMapped && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
            byte[] ipv4Bytes = new byte[4];
            System.arraycopy(b, 12, ipv4Bytes, 0, 4);
            return isProhibitedIpv4(ipv4Bytes);
        }

        // IPv4-compatible IPv6 address (deprecated ::x.x.x.x/96)
        boolean isCompat = true;
        for (int i = 0; i < 12; i++) {
            if (b[i] != 0) {
                isCompat = false;
                break;
            }
        }
        if (isCompat) {
            byte[] ipv4Bytes = new byte[4];
            System.arraycopy(b, 12, ipv4Bytes, 0, 4);
            return isProhibitedIpv4(ipv4Bytes);
        }

        // 6to4 prefix (2002::/16) - bytes 0-1 are 0x20, 0x02. Next 4 bytes are IPv4 address!
        if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x02) {
            byte[] ipv4Bytes = new byte[4];
            System.arraycopy(b, 2, ipv4Bytes, 0, 4);
            if (isProhibitedIpv4(ipv4Bytes)) {
                return true;
            }
        }

        // IPv4/IPv6 translation (64:ff9b::/96)
        if ((b[0] & 0xFF) == 0x00 && (b[1] & 0xFF) == 0x64
                && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B) {
            boolean restZero = true;
            for (int i = 4; i < 12; i++) {
                if (b[i] != 0) {
                    restZero = false;
                    break;
                }
            }
            if (restZero) {
                byte[] ipv4Bytes = new byte[4];
                System.arraycopy(b, 12, ipv4Bytes, 0, 4);
                if (isProhibitedIpv4(ipv4Bytes)) {
                    return true;
                }
            }
        }

        // Unique Local Address (ULA) - fc00::/7 (covers fc00::/8 and fd00::/8)
        if (((b[0] & 0xFF) & 0xFE) == 0xFC) {
            return true;
        }

        // Link-Local Unicast - fe80::/10 (fe80:: - febf::)
        if ((b[0] & 0xFF) == 0xFE && ((b[1] & 0xFF) & 0xC0) == 0x80) {
            return true;
        }

        // Multicast - ff00::/8
        if ((b[0] & 0xFF) == 0xFF) {
            return true;
        }

        // Discard-only prefix - 100::/64 (RFC 6666)
        if ((b[0] & 0xFF) == 0x01 && (b[1] & 0xFF) == 0x00) {
            boolean zero64 = true;
            for (int i = 2; i < 8; i++) {
                if (b[i] != 0) {
                    zero64 = false;
                    break;
                }
            }
            if (zero64) {
                return true;
            }
        }

        // Documentation - 2001:db8::/32 (RFC 3849)
        if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x01
                && (b[2] & 0xFF) == 0x0D && (b[3] & 0xFF) == 0xB8) {
            return true;
        }

        // Local-Use IPv4/IPv6 translation (64:ff9b:1::/48, RFC 8215)
        if ((b[0] & 0xFF) == 0x00 && (b[1] & 0xFF) == 0x64
                && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B
                && (b[4] & 0xFF) == 0x00 && (b[5] & 0xFF) == 0x01) {
            return true;
        }

        // Teredo tunneling prefix (2001:0000::/32, RFC 4380, RFC 6890)
        // Prohibited as non-routable on public IPv6 and prone to tunneling SSRF
        if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x01
                && (b[2] & 0xFF) == 0x00 && (b[3] & 0xFF) == 0x00) {
            return true;
        }

        // ORCHIDv2 (2001:20::/28, RFC 7343)
        if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x01
                && (b[2] & 0xFF) == 0x00 && ((b[3] & 0xFF) & 0xF0) == 0x20) {
            return true;
        }

        // Site-Local Unicast (fec0::/10, RFC 3879 - deprecated)
        if ((b[0] & 0xFF) == 0xFE && ((b[1] & 0xFF) & 0xC0) == 0xC0) {
            return true;
        }

        // Benchmarking - 2001:2::/48 (RFC 5180)
        return (b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x01
                && (b[2] & 0xFF) == 0x00 && (b[3] & 0xFF) == 0x02 && b[4] == 0 && b[5] == 0;
    }
}

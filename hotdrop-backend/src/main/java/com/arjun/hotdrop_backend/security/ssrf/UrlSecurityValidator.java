package com.arjun.hotdrop_backend.security.ssrf;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.*;

/**
 * Centralized security validator that inspects and validates URLs and destination IP addresses
 * to prevent Server-Side Request Forgery (SSRF) across the application.
 */
@Slf4j
@Component
public class UrlSecurityValidator {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    private static final Set<String> FORBIDDEN_TLDS = Set.of(
            ".local", ".internal", ".lan", ".home", ".corp", ".intranet",
            ".onion", ".arpa", ".test", ".example", ".invalid", ".localhost"
    );

    private static final Set<String> FORBIDDEN_HOSTS = Set.of(
            "localhost",
            "metadata.google.internal",
            "instance-data"
    );

    private final DnsResolver dnsResolver;

    public UrlSecurityValidator(DnsResolver dnsResolver) {
        this.dnsResolver = Objects.requireNonNull(dnsResolver, "DnsResolver must not be null");
    }

    /**
     * Validates an input URL string against SSRF rules.
     *
     * @param rawUrl the URL string to validate
     * @return UrlValidationResult indicating validity, parsed URI, and resolved addresses or error
     */
    public UrlValidationResult validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return UrlValidationResult.invalid("URL cannot be null or empty");
        }

        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException e) {
            return UrlValidationResult.invalid("Malformed URL syntax: " + e.getMessage());
        }

        return validate(uri);
    }

    /**
     * Validates a parsed URI against SSRF rules.
     *
     * @param uri the URI to validate
     * @return UrlValidationResult indicating validity, safe URI, and resolved addresses or error
     */
    public UrlValidationResult validate(URI uri) {
        if (uri == null) {
            return UrlValidationResult.invalid("URI cannot be null");
        }

        if (!uri.isAbsolute()) {
            return UrlValidationResult.invalid("URL must be absolute (must include scheme and host)");
        }

        // 1. Validate Scheme
        String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))) {
            return UrlValidationResult.invalid("Unsupported scheme: only HTTP and HTTPS are permitted");
        }

        // 2. Reject Embedded Credentials (User Info)
        if (uri.getUserInfo() != null) {
            return UrlValidationResult.invalid("URLs containing embedded credentials are not allowed");
        }
        String rawAuthority = uri.getRawAuthority();
        if (rawAuthority != null && rawAuthority.contains("@")) {
            return UrlValidationResult.invalid("URLs containing authority credentials are not allowed");
        }

        // 3. Validate Port
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            return UrlValidationResult.invalid("Invalid port number: " + port);
        }

        // 4. Validate Host
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return UrlValidationResult.invalid("Missing host in URL");
        }

        // Reject control characters or whitespace in host or authority
        if (containsWhitespaceOrControl(rawAuthority) || containsWhitespaceOrControl(host)) {
            return UrlValidationResult.invalid("Malformed host or authority contains invalid characters");
        }

        // Reject backslashes which can lead to parser differentials
        if (rawAuthority.contains("\\") || host.contains("\\")) {
            return UrlValidationResult.invalid("Host or authority contains illegal backslash character");
        }

        String normalizedHost = host.toLowerCase(Locale.ROOT);

        // Strip trailing dot if present (FQDN)
        if (normalizedHost.endsWith(".") && normalizedHost.length() > 1) {
            normalizedHost = normalizedHost.substring(0, normalizedHost.length() - 1);
        }

        // 5. Hostname Rule Enforcement
        if (FORBIDDEN_HOSTS.contains(normalizedHost)
                || normalizedHost.equals("localhost")
                || normalizedHost.endsWith(".localhost")) {
            return UrlValidationResult.invalid("Prohibited hostname: " + normalizedHost);
        }

        for (String forbiddenTld : FORBIDDEN_TLDS) {
            if (normalizedHost.endsWith(forbiddenTld)) {
                return UrlValidationResult.invalid("Prohibited internal TLD: " + normalizedHost);
            }
        }

        // Check for alternative IP representations (hex, integer, octal)
        if (normalizedHost.startsWith("0x") || normalizedHost.startsWith("0X")) {
            return UrlValidationResult.invalid("Hexadecimal IP representation is not allowed: " + normalizedHost);
        }

        // 6. Handle IPv6 Literals [::1]
        if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]")) {
            String innerIpv6 = normalizedHost.substring(1, normalizedHost.length() - 1);
            try {
                InetAddress addr = InetAddress.getByName(innerIpv6);
                if (IpAddressClassifier.isProhibited(addr)) {
                    return UrlValidationResult.invalid("IPv6 address is in a prohibited range: " + innerIpv6);
                }
                return UrlValidationResult.valid(uri, List.of(addr));
            } catch (UnknownHostException e) {
                return UrlValidationResult.invalid("Malformed IPv6 literal: " + innerIpv6);
            }
        }

        // 7. Handle IPv4 Literals (digits and dots)
        if (isPotentialIpv4Address(normalizedHost)) {
            if (!isValidStrictIpv4(normalizedHost)) {
                return UrlValidationResult.invalid("Malformed or alternate IPv4 representation (e.g. octal/decimal): " + normalizedHost);
            }
            try {
                InetAddress addr = InetAddress.getByName(normalizedHost);
                if (IpAddressClassifier.isProhibited(addr)) {
                    return UrlValidationResult.invalid("IPv4 address is in a prohibited range: " + normalizedHost);
                }
                return UrlValidationResult.valid(uri, List.of(addr));
            } catch (UnknownHostException e) {
                return UrlValidationResult.invalid("Invalid IPv4 address: " + normalizedHost);
            }
        }

        // 8. Domain Names - Single-label host check
        if (!normalizedHost.contains(".")) {
            return UrlValidationResult.invalid("Single-label internal hostnames are prohibited: " + normalizedHost);
        }

        // 9. Internationalized Domain Names (IDN) & DNS Resolution
        String asciiHost;
        try {
            asciiHost = IDN.toASCII(normalizedHost, IDN.ALLOW_UNASSIGNED);
        } catch (IllegalArgumentException e) {
            return UrlValidationResult.invalid("Invalid internationalized domain name: " + normalizedHost);
        }

        InetAddress[] resolvedAddresses;
        try {
            resolvedAddresses = dnsResolver.resolve(asciiHost);
        } catch (UnknownHostException e) {
            return UrlValidationResult.invalid("Hostname could not be resolved: " + asciiHost);
        } catch (Exception e) {
            log.warn("DNS resolution failed for {}: {}", asciiHost, e.getMessage());
            return UrlValidationResult.invalid("DNS resolution error: " + e.getMessage());
        }

        if (resolvedAddresses == null || resolvedAddresses.length == 0) {
            return UrlValidationResult.invalid("Hostname resolved to no addresses: " + asciiHost);
        }

        // 10. Validate EVERY resolved IP address
        List<InetAddress> safeAddresses = new ArrayList<>(resolvedAddresses.length);
        for (InetAddress address : resolvedAddresses) {
            if (IpAddressClassifier.isProhibited(address)) {
                return UrlValidationResult.invalid(
                        "Hostname '" + asciiHost + "' resolved to a prohibited destination IP: " + address.getHostAddress()
                );
            }
            safeAddresses.add(address);
        }

        return UrlValidationResult.valid(uri, safeAddresses);
    }

    private static boolean containsWhitespaceOrControl(String s) {
        if (s == null) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPotentialIpv4Address(String host) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c != '.' && !Character.isDigit(c)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidStrictIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) {
                return false;
            }
            // Disallow leading zeros (octal representation)
            if (part.length() > 1 && part.startsWith("0")) {
                return false;
            }
            try {
                int val = Integer.parseInt(part);
                if (val < 0 || val > 255) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }
}

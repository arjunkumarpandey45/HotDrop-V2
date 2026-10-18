package com.arjun.hotdrop_backend.security.ssrf;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Functional interface for resolving hostnames to IP addresses.
 * Facilitates injectable DNS resolution for testing and SSRF defense.
 */
@FunctionalInterface
public interface DnsResolver {
    InetAddress[] resolve(String host) throws UnknownHostException;
}

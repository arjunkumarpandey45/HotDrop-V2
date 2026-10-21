package com.arjun.hotdrop_backend.security.ssrf;

import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SchemePortResolver;
import org.apache.hc.client5.http.impl.io.DefaultHttpClientConnectionOperator;
import org.apache.hc.client5.http.io.ManagedHttpClientConnection;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.config.Lookup;
import org.apache.hc.core5.http.io.SocketConfig;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.net.NamedEndpoint;
import org.apache.hc.core5.util.Timeout;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.List;

/**
 * Hardened HTTP connection operator that intercepts socket connections before and after they are established.
 * Enforces strict SSRF defense at the connection layer:
 * 1. Pre-connection check on host address if provided directly in HttpHost.
 * 2. Post-connection check on the actual established socket destination IP, rejecting prohibited IPs.
 * 3. Enforces connection pinning against the validated IP addresses to prevent DNS rebinding.
 */
@Slf4j
public class HardenedHttpClientConnectionOperator extends DefaultHttpClientConnectionOperator {

    public HardenedHttpClientConnectionOperator(SchemePortResolver schemePortResolver,
                                                DnsResolver dnsResolver,
                                                Lookup<TlsSocketStrategy> tlsSocketStrategyLookup) {
        super(schemePortResolver, dnsResolver, tlsSocketStrategyLookup);
    }

    @Override
    public void connect(ManagedHttpClientConnection conn,
                        HttpHost host,
                        NamedEndpoint endpoint,
                        InetSocketAddress localAddress,
                        Timeout connectTimeout,
                        SocketConfig socketConfig,
                        Object attachment,
                        HttpContext context) throws IOException {

        if (host == null) {
            throw new IOException("SSRF connection blocked: target host cannot be null");
        }

        // 1. Pre-connect check: If target host has an explicit InetAddress already attached, check it
        if (host.getAddress() != null) {
            InetAddress targetAddress = host.getAddress();
            if (IpAddressClassifier.isProhibited(targetAddress)) {
                log.warn("SSRF connection blocked: prohibited target address {} for host '{}'",
                        targetAddress.getHostAddress(), host.getHostName());
                throw new IOException("SSRF connection blocked: destination IP " + targetAddress.getHostAddress()
                        + " is prohibited (loopback, private, link-local, multicast, or non-public)");
            }
        }

        // 2. Delegate connection establishment to DefaultHttpClientConnectionOperator
        // (which uses the configured DnsResolver to resolve and filter IP addresses before socket creation)
        super.connect(conn, host, endpoint, localAddress, connectTimeout, socketConfig, attachment, context);

        // 3. Post-connect defense-in-depth: verify actual remote address the socket connected to
        SocketAddress remoteSockAddr = conn.getRemoteAddress();
        if (remoteSockAddr instanceof InetSocketAddress inetSocketAddress) {
            InetAddress targetAddress = inetSocketAddress.getAddress();
            if (targetAddress != null) {
                if (IpAddressClassifier.isProhibited(targetAddress)) {
                    conn.close();
                    log.warn("SSRF connection blocked post-connect: prohibited target address {} for host '{}'",
                            targetAddress.getHostAddress(), host.getHostName());
                    throw new IOException("SSRF connection blocked: destination IP " + targetAddress.getHostAddress()
                            + " is prohibited (loopback, private, link-local, multicast, or non-public)");
                }

                // Connection-Layer Address Pinning Check (DNS Rebinding Defense)
                String hostName = host.getHostName();
                List<InetAddress> pinnedAddresses = null;

                if (hostName != null) {
                    pinnedAddresses = ConnectionPinningContext.getPinnedAddresses(hostName);
                }

                if (pinnedAddresses == null && context != null) {
                    @SuppressWarnings("unchecked")
                    List<InetAddress> contextPinned = (List<InetAddress>) context.getAttribute("ALLOWED_PINNED_ADDRESSES");
                    pinnedAddresses = contextPinned;
                }

                if (pinnedAddresses != null && !pinnedAddresses.isEmpty()) {
                    boolean matched = false;
                    for (InetAddress allowed : pinnedAddresses) {
                        if (allowed.equals(targetAddress)) {
                            matched = true;
                            break;
                        }
                    }
                    if (!matched) {
                        conn.close();
                        log.warn("SSRF DNS rebinding blocked: target address {} does not match validated address(es) {} for host '{}'",
                                targetAddress.getHostAddress(), pinnedAddresses, hostName);
                        throw new IOException("SSRF DNS rebinding blocked: target IP " + targetAddress.getHostAddress()
                                + " does not match pre-validated address(es) " + pinnedAddresses + " for host '" + hostName + "'");
                    }
                }
            }
        }
    }
}

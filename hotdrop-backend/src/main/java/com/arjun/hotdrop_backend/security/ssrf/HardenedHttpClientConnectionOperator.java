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
import java.util.List;

/**
 * Hardened HTTP connection operator that intercepts socket connections before they are established.
 * Enforces strict SSRF defense at the connection layer:
 * 1. Checks the destination IP address immediately prior to socket creation, rejecting prohibited IPs.
 * 2. Enforces connection pinning against the validated IP addresses to prevent DNS rebinding.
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
                        InetSocketAddress remoteAddress,
                        Timeout connectTimeout,
                        SocketConfig socketConfig,
                        Object attachment,
                        HttpContext context) throws IOException {

        if (remoteAddress == null || remoteAddress.getAddress() == null) {
            throw new IOException("SSRF connection blocked: target remote address cannot be null");
        }

        InetAddress targetAddress = remoteAddress.getAddress();

        // 1. Connection-Layer Prohibited Destination Check
        if (IpAddressClassifier.isProhibited(targetAddress)) {
            log.warn("SSRF connection blocked: prohibited target address {} for host '{}'",
                    targetAddress.getHostAddress(), host != null ? host.getHostName() : "unknown");
            throw new IOException("SSRF connection blocked: destination IP " + targetAddress.getHostAddress()
                    + " is prohibited (loopback, private, link-local, multicast, or non-public)");
        }

        // 2. Connection-Layer Address Pinning Check (DNS Rebinding Defense)
        String hostName = host != null ? host.getHostName() : null;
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
                log.warn("SSRF DNS rebinding blocked: target address {} does not match validated address(es) {} for host '{}'",
                        targetAddress.getHostAddress(), pinnedAddresses, hostName);
                throw new IOException("SSRF DNS rebinding blocked: target IP " + targetAddress.getHostAddress()
                        + " does not match pre-validated address(es) " + pinnedAddresses + " for host '" + hostName + "'");
            }
        }

        // 3. Delegate to establish socket with TLS SNI & hostname verification preserved
        super.connect(conn, host, endpoint, remoteAddress, connectTimeout, socketConfig, attachment, context);
    }
}

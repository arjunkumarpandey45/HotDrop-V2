package com.arjun.hotdrop_backend.security.ssrf;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Default system DNS resolver using standard Java networking resolution.
 */
@Component
public class SystemDnsResolver implements DnsResolver {

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        return InetAddress.getAllByName(host);
    }
}

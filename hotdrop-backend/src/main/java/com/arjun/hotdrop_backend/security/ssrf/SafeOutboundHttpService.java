package com.arjun.hotdrop_backend.security.ssrf;

public interface SafeOutboundHttpService {

    LinkCheckResult checkLink(String url);

    SafeHttpResponse fetchHtmlResponse(String url);

    SafeHttpResponse fetchProbeResponse(String probeUrl);

    boolean ping(String url);
}

package com.arjun.hotdrop_backend.security.ssrf;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Data
@Component
@ConfigurationProperties(prefix = "app.ssrf")
public class SafeOutboundHttpProperties {

    private Duration connectTimeout = Duration.ofSeconds(5);

    private Duration requestTimeout = Duration.ofSeconds(10);

    private Duration probeTimeout = Duration.ofMillis(1500);

    private Duration overallDeadline = Duration.ofSeconds(15);

    private Duration probeOverallDeadline = Duration.ofMillis(2500);

    private int maxRedirects = 5;

    private int maxHtmlBodyBytes = 2 * 1024 * 1024;

    private int maxProbeBodyBytes = 100 * 1024;

    private int maxDrainBytes = 8192;

    private boolean requirePinning = false;
}

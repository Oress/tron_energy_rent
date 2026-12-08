package org.ipan.nrgyrent.fixedfloat;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.fixedfloat")
public class FixedFloatConfig {
    static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(30);
    static final Duration DEFAULT_WRITE_TIMEOUT = Duration.ofSeconds(30);
    static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(60);
    static final Duration DEFAULT_CALL_TIMEOUT = Duration.ofSeconds(90);
    static final Duration DEFAULT_PING_INTERVAL = Duration.ofSeconds(30);

    private String baseUrl = "https://ff.io/api/v2";
    private String apiKey;
    private String apiSecret;
    private String refcode;
    private Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;
    private Duration writeTimeout = DEFAULT_WRITE_TIMEOUT;
    private Duration readTimeout = DEFAULT_READ_TIMEOUT;
    private Duration callTimeout = DEFAULT_CALL_TIMEOUT;
    private Duration pingInterval = DEFAULT_PING_INTERVAL;
}

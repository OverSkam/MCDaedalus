package overskam.projectM.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
        Rule loginPerAccount,
        Rule loginPerIp,
        Rule registerPerIp,
        Rule mailPerEmail,
        Rule mailPerIp,
        Rule buildsPerUser
) {
    public record Rule(int limit, Duration window) {
    }
}

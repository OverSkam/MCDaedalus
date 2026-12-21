package overskam.projectM.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("app.limits")
public record ProjectLimits(int projectsPerUser, DataSize projectSize) {
}

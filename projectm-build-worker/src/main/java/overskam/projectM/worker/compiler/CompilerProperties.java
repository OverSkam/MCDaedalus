package overskam.projectM.worker.compiler;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.compiler")
public record CompilerProperties(
        String spigotApiPath,
        String visualRuntimePath,
        Duration timeout,
        int maxHeapMb
) {
}

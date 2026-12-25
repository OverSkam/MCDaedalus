package overskam.projectM.worker.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Every build leaves a JAR in the storage, so without this it would grow forever. The build itself
 * stays in the history, and the newest JAR of a project is kept however old it is.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArtifactCleaner {
    private static final int BATCH = 100;
    
    private final PluginBuildRepository buildRepository;
    private final ArtifactStorageService artifactStorageService;
    
    @Value("${app.storage.retention}")
    private Duration retention;
    
    @Scheduled(initialDelay = 5, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    public void deleteExpiredArtifacts() {
        LocalDateTime threshold = LocalDateTime.now().minus(retention);
        int deleted = 0;
        List<PluginBuild> expired;
        do {
            expired = buildRepository.findWithExpiredArtifact(threshold, Limit.of(BATCH));
            for (PluginBuild build : expired) {
                // The file goes first: if the second step fails, the next run repeats both
                artifactStorageService.deleteByKey(build.getArtifactKey());
                buildRepository.forgetArtifact(build.getId());
                deleted++;
            }
        } while (expired.size() == BATCH);
        
        if (deleted > 0)
            log.info("Deleted {} artifacts older than {} days", deleted, retention.toDays());
    }
}

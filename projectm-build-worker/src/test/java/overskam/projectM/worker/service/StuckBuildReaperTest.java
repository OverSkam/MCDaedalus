package overskam.projectM.worker.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.worker.AbstractWorkerIntegrationTest;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
@Import(StuckBuildReaper.class)
class StuckBuildReaperTest extends AbstractWorkerIntegrationTest {
    
    @Autowired
    private StuckBuildReaper reaper;
    
    @Autowired
    private PluginBuildRepository pluginBuildRepository;
    
    @Autowired
    private TestEntityManager testEntityManager;
    
    @Test
    @DisplayName("Fails stale running or queued builds")
    void failsStaleBuilds() {
        String stuckRunning = saveBuild(BuildStatus.RUNNING, 20);
        String freshRunning = saveBuild(BuildStatus.RUNNING, 10);
        String stuckQueued  = saveBuild(BuildStatus.QUEUED, 45);
        String freshQueued  = saveBuild(BuildStatus.QUEUED, 5);
        
        reaper.failStuckBuilds();
        
        PluginBuild firstUpdate = pluginBuildRepository.findByProjectId(stuckRunning).getFirst();
        assertEquals(BuildStatus.FAILED, firstUpdate.getStatus());
        assertEquals("Build timed out", firstUpdate.getErrorMessage());
        assertEquals(BuildStatus.RUNNING, pluginBuildRepository.findByProjectId(freshRunning).getFirst().getStatus());
        PluginBuild thirdUpdate = pluginBuildRepository.findByProjectId(stuckQueued).getFirst();
        assertEquals(BuildStatus.FAILED,thirdUpdate.getStatus());
        assertEquals("Build was never picked up", thirdUpdate.getErrorMessage());
        assertEquals(BuildStatus.QUEUED, pluginBuildRepository.findByProjectId(freshQueued).getFirst().getStatus());
    }
    
    private String saveBuild(BuildStatus status, int minutesAgo) {
        String projectId = UUID.randomUUID().toString();
        PluginBuild build = new PluginBuild();
        build.setOwnerId(UUID.randomUUID());
        build.setProjectId(projectId);
        build.setStatus(status);
        build.setCreateDate(LocalDateTime.now());
        build.setLastModifiedDate(LocalDateTime.now());
        UUID id = pluginBuildRepository.save(build).getId();
        
        testEntityManager.getEntityManager()
                .createQuery("update PluginBuild b set b.lastModifiedDate = :moment where b.id = :id")
                .setParameter("moment", LocalDateTime.now().minusMinutes(minutesAgo))
                .setParameter("id", id)
                .executeUpdate();
        
        return projectId;
    }
}

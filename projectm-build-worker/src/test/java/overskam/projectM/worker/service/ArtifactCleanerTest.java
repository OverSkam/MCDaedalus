package overskam.projectM.worker.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.worker.AbstractWorkerIntegrationTest;
import overskam.projectM.worker.config.JpaAuditingConfig;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = "app.storage.retention=30d")
@Import({JpaAuditingConfig.class, ArtifactCleaner.class})
class ArtifactCleanerTest extends AbstractWorkerIntegrationTest {
    
    @MockitoBean
    private ArtifactStorageService storage;
    
    @Autowired
    private ArtifactCleaner cleaner;
    
    @Autowired
    private PluginBuildRepository buildRepository;
    
    @Autowired
    private TestEntityManager entityManager;
    
    @Test
    @DisplayName("Deletes old JARs but never the newest one of a project")
    void deletesOldArtifacts() {
        UUID oldest = saveBuild("busy", 50, "oldest.jar");
        UUID old = saveBuild("busy", 40, "old.jar");
        UUID recent = saveBuild("busy", 5, "recent.jar");
        UUID onlyOne = saveBuild("quiet", 300, "only.jar");
        
        cleaner.deleteExpiredArtifacts();
        
        assertNull(artifactOf(oldest));
        assertNull(artifactOf(old));
        assertEquals("recent.jar", artifactOf(recent));
        assertEquals("only.jar", artifactOf(onlyOne));
        verify(storage).deleteByKey("oldest.jar");
        verify(storage).deleteByKey("old.jar");
        verifyNoMoreInteractions(storage);
    }
    
    @Test
    @DisplayName("A failed build does not count as the newest JAR")
    void keepsLastWorkingJar() {
        UUID working = saveBuild("broken", 60, "working.jar");
        saveBuild("broken", 1, null);
        
        cleaner.deleteExpiredArtifacts();
        
        assertEquals("working.jar", artifactOf(working));
    }
    
    @Test
    @DisplayName("Remembers a JAR that the storage failed to delete")
    void keepsKeyWhenDeletionFails() {
        UUID old = saveBuild("unlucky", 40, "old.jar");
        saveBuild("unlucky", 1, "new.jar");
        doThrow(new IllegalStateException("storage is down")).when(storage).deleteByKey(any());
        
        assertThrows(IllegalStateException.class, () -> cleaner.deleteExpiredArtifacts());
        
        assertEquals("old.jar", artifactOf(old));
    }
    
    private String artifactOf(UUID id) {
        return buildRepository.findById(id).orElseThrow().getArtifactKey();
    }
    
    private UUID saveBuild(String projectId, int daysAgo, String artifactKey) {
        PluginBuild build = new PluginBuild();
        build.setOwnerId(UUID.randomUUID());
        build.setProjectId(projectId);
        build.setStatus(artifactKey == null ? BuildStatus.FAILED : BuildStatus.SUCCESS);
        build.setArtifactKey(artifactKey);
        UUID id = buildRepository.saveAndFlush(build).getId();
        
        // The creation time is set by auditing and cannot be changed through the entity
        entityManager.getEntityManager()
                .createNativeQuery("UPDATE plugin_builds SET create_date = :moment WHERE id = :id")
                .setParameter("moment", LocalDateTime.now().minusDays(daysAgo))
                .setParameter("id", id)
                .executeUpdate();
        entityManager.clear();
        return id;
    }
}

package overskam.projectM.worker.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.worker.AbstractWorkerIntegrationTest;
import overskam.projectM.worker.config.JpaAuditingConfig;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.worker.service.WorkerPluginBuildService.Claim;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import({JpaAuditingConfig.class, WorkerPluginBuildService.class})
class WorkerPluginBuildServiceTest extends AbstractWorkerIntegrationTest {
    
    @Autowired
    private PluginBuildRepository pluginBuildRepository;
    
    @Autowired
    private WorkerPluginBuildService pluginBuildService;
  
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Only one worker can claim the build")
    void onlyOneWorkerCanClaimBuild() throws Exception {
        UUID ownerId = UUID.randomUUID();
        String projectId = UUID.randomUUID().toString();
        PluginBuild build = new PluginBuild();
        build.setOwnerId(ownerId);
        build.setProjectId(projectId);
        build.setStatus(BuildStatus.QUEUED);
        UUID buildId = pluginBuildRepository.save(build).getId();
        
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        
        List<Future<Boolean>> futures = new ArrayList<>();
        
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                return pluginBuildService.claim(buildId, false).isPresent();
            }));
        }
        
        startGate.countDown();
        
        int claimed = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(30, TimeUnit.SECONDS)) {
                claimed++;
            }
        }
        
        pool.shutdown();
        
        assertEquals(1, claimed);
        assertEquals(BuildStatus.RUNNING, pluginBuildRepository.findByProjectId(projectId).getFirst().getStatus());
    }
    
    @Test
    @DisplayName("Keeps long validation reports whole and shortens long messages")
    void storesReportsWholeAndShortensMessages() {
        PluginBuild invalid = runningBuild();
        PluginBuild failed = runningBuild();
        String reports = "[\"" + "x".repeat(10_000) + "\"]";
        
        pluginBuildService.markInvalid(new Claim(invalid.getId(), 0), reports);
        pluginBuildService.markFailed(new Claim(failed.getId(), 0), "y".repeat(10_000));
        
        assertEquals(reports, pluginBuildRepository.findById(invalid.getId()).orElseThrow().getErrorDetails());
        assertEquals(2000, pluginBuildRepository.findById(failed.getId()).orElseThrow().getErrorMessage().length());
    }
    
    @Test
    @DisplayName("Leaves a running build alone unless the broker redelivered its message")
    void doesNotStealRunningBuild() {
        PluginBuild build = runningBuild();
        
        assertTrue(pluginBuildService.claim(build.getId(), false).isEmpty());
    }
    
    @Test
    @DisplayName("Takes over the build of a dead worker, which can no longer finish it")
    void takesOverBuildOfDeadWorker() {
        PluginBuild build = runningBuild();
        Claim lost = new Claim(build.getId(), 0);
        
        Claim current = pluginBuildService.claim(build.getId(), true).orElseThrow();
        
        assertFalse(pluginBuildService.markSuccess(lost, "lost.jar"));
        pluginBuildService.release(lost);
        assertTrue(pluginBuildService.markSuccess(current, "current.jar"));
        assertEquals("current.jar", pluginBuildRepository.findById(build.getId()).orElseThrow().getArtifactKey());
    }
    
    @Test
    @DisplayName("Fails a build that keeps killing the worker")
    void stopsEndlessRedelivery() {
        UUID id = runningBuild().getId();
        
        for (int i = 0; i < 5; i++)
            assertTrue(pluginBuildService.claim(id, true).isPresent());
        
        assertTrue(pluginBuildService.claim(id, true).isEmpty());
        assertEquals(BuildStatus.FAILED, pluginBuildRepository.findById(id).orElseThrow().getStatus());
    }
    
    private PluginBuild runningBuild() {
        PluginBuild build = new PluginBuild();
        build.setOwnerId(UUID.randomUUID());
        build.setProjectId(UUID.randomUUID().toString());
        build.setStatus(BuildStatus.RUNNING);
        return pluginBuildRepository.saveAndFlush(build);
    }
}

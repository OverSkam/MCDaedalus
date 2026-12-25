package overskam.projectM;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import overskam.projectM.common.model.Project;
import overskam.projectM.dto.BuildQueuedResponse;
import overskam.projectM.dto.ProjectMetadataRequest;
import overskam.projectM.enums.ErrorCode;
import overskam.projectM.exception.ConflictException;
import overskam.projectM.exception.NotFoundException;
import overskam.projectM.repository.jpa.OutboxRepository;
import overskam.projectM.repository.jpa.PluginBuildRepository;
import overskam.projectM.repository.mongo.BuildSnapshotRepository;
import overskam.projectM.repository.mongo.ProjectRepository;
import overskam.projectM.service.OutboxRelay;
import overskam.projectM.service.PluginBuildService;
import overskam.projectM.service.ProjectService;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * There is no broker in this test on purpose.
 */
@SpringBootTest(properties = {
        "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw",
        "spring.rabbitmq.port=1"
})
class BuildPublishIntegrationTest extends AbstractIntegrationTest {
    
    @Autowired
    private PluginBuildService pluginBuildService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private OutboxRelay outboxRelay;
    @Autowired
    private OutboxRepository outboxRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private PluginBuildRepository buildRepository;
    @Autowired
    private BuildSnapshotRepository snapshotRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;
    
    private final UUID ownerId = UUID.randomUUID();
    
    @Test
    @DisplayName("Accepts a build while the broker is down and keeps its message")
    void keepsMessageWhileBrokerIsDown() {
        String projectId = saveProject();
        
        BuildQueuedResponse response = pluginBuildService.buildProject(ownerId, projectId);
        outboxRelay.relay();
        
        assertTrue(buildRepository.existsById(response.buildId()));
        assertEquals(1, messagesAbout(projectId));
    }
    
    @Test
    @DisplayName("Stores neither the build nor the message when the transaction is undone")
    void storesNothingWhenTransactionRollsBack() {
        String projectId = saveProject();
        
        UUID buildId = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            return pluginBuildService.buildProject(ownerId, projectId).buildId();
        });
        
        assertFalse(buildRepository.existsById(buildId));
        assertEquals(0, messagesAbout(projectId));
    }
    
    @Test
    @DisplayName("Builds the project as it was when the build was requested")
    void keepsProjectOfTheRequest() {
        String projectId = saveProject();
        
        UUID buildId = pluginBuildService.buildProject(ownerId, projectId).buildId();
        projectService.updateProjectMetadata(ownerId, projectId, new ProjectMetadataRequest("Renamed"));
        
        assertEquals(ownerId.toString(), snapshotRepository.findById(buildId).orElseThrow().getProjectName());
        assertEquals(0, buildRepository.findById(buildId).orElseThrow().getProjectRevision());
        assertEquals(1, projectRepository.findById(projectId).orElseThrow().getRevision());
    }
    
    @Test
    @DisplayName("Answers with a conflict to a second build, even when both are requested at once")
    void refusesConcurrentBuilds() throws Exception {
        String projectId = saveProject();
        int requests = 5;
        
        List<Future<BuildQueuedResponse>> answers;
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            answers = pool.invokeAll(Collections.nCopies(requests,
                    () -> pluginBuildService.buildProject(ownerId, projectId)));
        }
        
        int queued = 0;
        for (Future<BuildQueuedResponse> answer : answers) {
            if (answer.state() == Future.State.SUCCESS)
                queued++;
            else
                assertEquals(ErrorCode.BUILD_IN_PROGRESS,
                        assertInstanceOf(ConflictException.class, answer.exceptionNow()).getCode());
        }
        assertEquals(1, queued);
    }
    
    @Test
    @DisplayName("Does not build a project of another user")
    void hidesProjectOfAnotherUser() {
        String projectId = saveProject();
        
        assertThrows(NotFoundException.class, () -> pluginBuildService.buildProject(UUID.randomUUID(), projectId));
    }
    
    @Test
    @DisplayName("Deletes a project while the broker is down and keeps the cleanup message")
    void deletesProjectWhileBrokerIsDown() {
        String projectId = saveProject();
        
        projectService.deleteProject(ownerId, projectId);
        
        assertFalse(projectRepository.existsById(projectId));
        assertEquals(1, messagesAbout(projectId));
    }
    
    private String saveProject() {
        Project project = new Project();
        project.setOwnerId(ownerId);
        project.setName(ownerId.toString());
        return projectRepository.save(project).getId();
    }
    
    private long messagesAbout(String projectId) {
        return outboxRepository.findAll().stream()
                .filter(message -> message.getPayload().contains(projectId))
                .count();
    }
}

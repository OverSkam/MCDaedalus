package overskam.projectM;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import overskam.projectM.common.model.Project;
import overskam.projectM.dto.BuildQueuedResponse;
import overskam.projectM.repository.jpa.OutboxRepository;
import overskam.projectM.repository.jpa.PluginBuildRepository;
import overskam.projectM.repository.mongo.ProjectRepository;
import overskam.projectM.service.OutboxRelay;
import overskam.projectM.service.PluginBuildService;
import overskam.projectM.service.ProjectService;

import java.util.UUID;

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

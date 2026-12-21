package overskam.projectM;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import overskam.projectM.common.dto.CompileTaskMessage;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.dto.BuildQueuedResponse;
import overskam.projectM.common.model.Project;
import overskam.projectM.repository.jpa.OutboxRepository;
import overskam.projectM.repository.mongo.ProjectRepository;
import overskam.projectM.service.OutboxRelay;
import overskam.projectM.service.OutboxService;
import overskam.projectM.service.PluginBuildService;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
class CompileFlowIntegrationTest extends AbstractIntegrationTest {
    
    @ServiceConnection
    static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4.4-management");
    
    @Autowired
    private PluginBuildService pluginBuildService;
    
    @Autowired
    private ProjectRepository projectRepository;
    
    @Autowired
    private RabbitTemplate rabbitTemplate;
    
    @Autowired
    private OutboxService outboxService;
    
    @Autowired
    private OutboxRelay outboxRelay;
    
    @Autowired
    private OutboxRepository outboxRepository;
    
    @Autowired
    private TransactionTemplate transactionTemplate;
    
    @Test
    @DisplayName("Moves the compile task from the outbox to the queue once the broker confirms it")
    void relaysCompileMessageToTheQueue() {
        // Other tests share the database and may have left messages behind
        outboxRepository.deleteAll();
        UUID ownerId = UUID.randomUUID();
        Project project = new Project();
        project.setOwnerId(ownerId);
        project.setName(ownerId.toString());
        String projectId = projectRepository.save(project).getId();
        
        BuildQueuedResponse response = pluginBuildService.buildProject(ownerId, projectId);
        outboxRelay.relay();
        
        CompileTaskMessage received = rabbitTemplate.receiveAndConvert(
                RabbitMqNames.COMPILE_TASK_QUEUE, 5000,
                new ParameterizedTypeReference<>() {});
        
        assertEquals(new CompileTaskMessage(response.buildId(), projectId, ownerId), received);
        assertEquals(0, outboxRepository.count());
    }
    
    @Test
    @DisplayName("Keeps a message that no queue would receive")
    void keepsUnroutableMessage() {
        outboxRepository.deleteAll();
        transactionTemplate.executeWithoutResult(status ->
                outboxService.enqueue(RabbitMqNames.COMPILE_EXCHANGE, "no.such.key", "lost"));
        
        outboxRelay.relay();
        
        assertEquals(1, outboxRepository.count());
        outboxRepository.deleteAll();
    }
}

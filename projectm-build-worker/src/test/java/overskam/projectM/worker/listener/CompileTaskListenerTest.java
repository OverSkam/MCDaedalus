package overskam.projectM.worker.listener;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import overskam.projectM.common.dto.CompileTaskMessage;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.worker.AbstractWorkerIntegrationTest;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;
import overskam.projectM.worker.repository.mongo.BuildSnapshotRepository;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class CompileTaskListenerTest extends AbstractWorkerIntegrationTest {
    
    @ServiceConnection
    static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4.4-management");
    
    @MockitoBean
    private BuildSnapshotRepository snapshotRepository;
    
    @Autowired
    private RabbitTemplate rabbitTemplate;
    
    @Autowired
    private PluginBuildRepository pluginBuildRepository;
    
    @Test
    @DisplayName("A compile that keeps failing ends in the dead-letter queue and fails the build")
    void failedCompilingGoesToDeadLetterQueue() {
        UUID ownerId = UUID.randomUUID();
        String projectId = UUID.randomUUID().toString();
        PluginBuild build = new PluginBuild();
        build.setOwnerId(ownerId);
        build.setProjectId(projectId);
        build.setStatus(BuildStatus.QUEUED);
        UUID buildId = pluginBuildRepository.save(build).getId();
        
        when(snapshotRepository.findById(buildId)).thenThrow(new RuntimeException());
        
        rabbitTemplate.convertAndSend(
                RabbitMqNames.COMPILE_EXCHANGE,
                RabbitMqNames.COMPILE_REQUEST_ROUTING_KEY,
                new CompileTaskMessage(buildId, projectId, ownerId)
        );
        
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertNotNull(rabbitTemplate.receiveAndConvert(
                        RabbitMqNames.COMPILE_DLQ, 500,
                        new ParameterizedTypeReference<CompileTaskMessage>() {})));
        
        PluginBuild failed = pluginBuildRepository.findByProjectId(projectId).getFirst();
        assertEquals(BuildStatus.FAILED, failed.getStatus());
        assertNotNull(failed.getErrorMessage());
        verify(snapshotRepository, atLeast(2)).findById(buildId);
        verify(snapshotRepository, never()).deleteById(buildId);
    }
    
    @Test
    @DisplayName("Marks the build failed and accepts the message when its snapshot is gone")
    void marksBuildFailedWhenSnapshotIsGone() {
        UUID ownerId = UUID.randomUUID();
        String projectId = UUID.randomUUID().toString();
        PluginBuild build = new PluginBuild();
        build.setOwnerId(ownerId);
        build.setProjectId(projectId);
        build.setStatus(BuildStatus.QUEUED);
        UUID buildId = pluginBuildRepository.save(build).getId();
        
        when(snapshotRepository.findById(buildId)).thenReturn(Optional.empty());
        
        rabbitTemplate.convertAndSend(
                RabbitMqNames.COMPILE_EXCHANGE,
                RabbitMqNames.COMPILE_REQUEST_ROUTING_KEY,
                new CompileTaskMessage(buildId, projectId, ownerId)
        );
        
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            PluginBuild updated = pluginBuildRepository.findByProjectId(projectId).getFirst();
            assertEquals(BuildStatus.FAILED, updated.getStatus());
            assertEquals("The build is out of date, please start it again", updated.getErrorMessage());
        });
        
        verify(snapshotRepository, times(1)).findById(buildId);
        assertNull(rabbitTemplate.receiveAndConvert(RabbitMqNames.COMPILE_DLQ, 1000));
    }
}

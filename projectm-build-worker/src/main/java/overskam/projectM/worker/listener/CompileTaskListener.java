package overskam.projectM.worker.listener;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import overskam.projectM.common.dto.CompileTaskMessage;
import overskam.projectM.common.model.Project;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.worker.compiler.CompileResult;
import overskam.projectM.worker.compiler.IsolatedCompiler;
import overskam.projectM.worker.repository.mongo.ProjectRepository;
import overskam.projectM.worker.service.ArtifactStorageService;
import overskam.projectM.worker.service.WorkerPluginBuildService;
import overskam.projectM.worker.service.WorkerPluginBuildService.Claim;

import java.io.IOException;

@Slf4j
@Component
@AllArgsConstructor
public class CompileTaskListener {
    private final ProjectRepository projectRepository;
    private final WorkerPluginBuildService pluginBuildService;
    private final IsolatedCompiler compiler;
    private final ArtifactStorageService artifactStorageService;
    
    @RabbitListener(queues = RabbitMqNames.COMPILE_TASK_QUEUE)
    public void handleCompileTask(
            CompileTaskMessage message,
            @Header(name = AmqpHeaders.REDELIVERED, defaultValue = "false") boolean redelivered
    ) throws IOException {
        log.info("Received compile task: {}", message);
        
        Claim claim = pluginBuildService.claim(message.buildId(), redelivered).orElse(null);
        if (claim == null) {
            log.info("Build already claimed or finished, skipping. buildId={}", message.buildId());
            return;
        }
        
        try {
            build(message, claim);
        } catch (IOException | RuntimeException e) {
            pluginBuildService.release(claim);
            throw e;
        }
    }
    
    private void build(CompileTaskMessage message, Claim claim) throws IOException {
        Project project = projectRepository.findByIdAndOwnerId(message.projectId(), message.ownerId()).orElse(null);
        if (project == null) {
            pluginBuildService.markFailed(claim, "Project no longer exists");
            return;
        }
        
        CompileResult result = compiler.compile(project.getName(), project.getProjectData());
        switch (result.status()) {
            case INVALID -> pluginBuildService.markInvalid(claim, result.reportsJson());
            case FAILED -> pluginBuildService.markFailed(claim, result.message());
            case SUCCESS -> store(claim, result.jar());
        }
    }
    
    private void store(Claim claim, byte[] jar) {
        String artifactKey = artifactStorageService.saveJar(claim.buildId(), claim.attempt(), jar);
        if (pluginBuildService.markSuccess(claim, artifactKey))
            return;
        
        try {
            artifactStorageService.deleteByKey(artifactKey);
        } catch (RuntimeException e) {
            log.warn("Could not delete orphaned artifact {}", artifactKey, e);
        }
    }
}

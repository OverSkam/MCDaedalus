package overskam.projectM.worker.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.stereotype.Component;
import overskam.projectM.common.dto.CompileTaskMessage;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.worker.service.WorkerPluginBuildService;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs when a message has used up its retries. A compile task also fails its build right away, so
 * the user can start another one instead of waiting for the reaper.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeadLetterRecoverer implements MessageRecoverer {
    private final WorkerPluginBuildService pluginBuildService;
    private final ObjectMapper objectMapper;
    private final MessageRecoverer rejecting = new RejectAndDontRequeueRecoverer();
    
    @Override
    public void recover(Message message, Throwable cause) {
        if (RabbitMqNames.COMPILE_TASK_QUEUE.equals(message.getMessageProperties().getConsumerQueue()))
            failBuild(message);
        
        rejecting.recover(message, cause);
    }
    
    private void failBuild(Message message) {
        try {
            CompileTaskMessage task = objectMapper.readValue(message.getBody(), CompileTaskMessage.class);
            pluginBuildService.giveUp(task.buildId(), "The build failed because of an internal error, please try again");
        } catch (RuntimeException e) {
            // The message still has to reach the dead-letter queue; the reaper will fail the build later
            log.error("Could not fail the build of a dead-lettered message", e);
        }
    }
}

package overskam.projectM.worker.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import overskam.projectM.common.mq.RabbitMqNames;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Nothing consumes the dead-letter queues, so without this a message there would go unnoticed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeadLetterMonitor {
    private static final List<String> QUEUES = List.of(
            RabbitMqNames.COMPILE_DLQ, RabbitMqNames.CLEANUP_DLQ, RabbitMqNames.MAIL_DLQ);
    
    private final AmqpAdmin amqpAdmin;
    
    @Scheduled(fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
    public void reportDeadLetters() {
        for (String queue : QUEUES) {
            try {
                QueueInformation info = amqpAdmin.getQueueInfo(queue);
                if (info != null && info.getMessageCount() > 0)
                    log.error("{} message(s) are waiting in {} and need attention", info.getMessageCount(), queue);
            } catch (AmqpException e) {
                log.warn("Could not check {}: {}", queue, e.getMessage());
            }
        }
    }
}

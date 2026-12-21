package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.common.dto.CompileTaskMessage;

@Service
@RequiredArgsConstructor
public class BuildQueuePublisher {
    private final OutboxService outboxService;
    
    public void publish(CompileTaskMessage message) {
        outboxService.enqueue(
                RabbitMqNames.COMPILE_EXCHANGE,
                RabbitMqNames.COMPILE_REQUEST_ROUTING_KEY,
                message
        );
    }
}

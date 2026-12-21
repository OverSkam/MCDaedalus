package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.model.OutboxMessage;
import overskam.projectM.repository.jpa.OutboxRepository;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves messages from the outbox table to RabbitMQ. A crash between the confirm and the commit
 * sends a message twice, which the consumers tolerate; it can never lose one.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;
    
    private final OutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    
    @Scheduled(fixedDelayString = "${app.outbox.poll-interval}", initialDelayString = "${app.outbox.poll-interval}")
    @Transactional
    public void relay() {
        for (OutboxMessage message : outboxRepository.lockOldest()) {
            try {
                send(message);
            } catch (AmqpException | ExecutionException | TimeoutException e) {
                log.warn("Message {} was not delivered, it stays in the outbox: {}", message.getId(), e.toString());
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            outboxRepository.delete(message);
            log.info("Message {} was sent to {}", message.getId(), message.getExchange());
        }
    }
    
    private void send(OutboxMessage outbox) throws ExecutionException, TimeoutException, InterruptedException {
        Message message = MessageBuilder
                .withBody(outbox.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .build();
        CorrelationData correlation = new CorrelationData(outbox.getId().toString());
        
        rabbitTemplate.send(outbox.getExchange(), outbox.getRoutingKey(), message, correlation);
        
        CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!confirm.ack())
            throw new AmqpException("Broker refused the message: " + confirm.reason());
        if (correlation.getReturned() != null)
            throw new AmqpException("No queue is bound for " + outbox.getRoutingKey());
    }
}

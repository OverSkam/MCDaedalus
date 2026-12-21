package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.model.OutboxMessage;
import overskam.projectM.repository.jpa.OutboxRepository;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class OutboxService {
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    
    /**
     * Stores the message in the caller's transaction: it is sent if and only if that one commits.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String exchange, String routingKey, Object payload) {
        OutboxMessage message = new OutboxMessage();
        message.setExchange(exchange);
        message.setRoutingKey(routingKey);
        message.setPayload(objectMapper.writeValueAsString(payload));
        outboxRepository.save(message);
    }
}

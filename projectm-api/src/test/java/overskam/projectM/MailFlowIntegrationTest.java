package overskam.projectM;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.dto.RegisterRequest;
import overskam.projectM.repository.jpa.OutboxRepository;
import overskam.projectM.repository.jpa.UserRepository;
import overskam.projectM.service.AuthService;
import overskam.projectM.service.OutboxRelay;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
@TestPropertySource(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=true",
        "spring.rabbitmq.listener.simple.retry.initial-interval=50ms",
        "spring.rabbitmq.listener.simple.retry.max-interval=50ms"
})
class MailFlowIntegrationTest extends AbstractIntegrationTest {
    
    @ServiceConnection
    static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4.4-management");
    
    @MockitoBean
    private JavaMailSender mailSender;
    
    @Autowired
    private AuthService authService;
    
    @Autowired
    private OutboxRelay outboxRelay;
    
    @Autowired
    private OutboxRepository outboxRepository;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private RabbitTemplate rabbitTemplate;
    
    private final String email = UUID.randomUUID() + "@test.com";
    
    @BeforeEach
    void clean() {
        // Other tests share the database and may have left messages behind
        outboxRepository.deleteAll();
    }
    
    @Test
    @DisplayName("Registers without waiting for the mail server and sends the link afterwards")
    void sendsVerificationAfterRegistration() {
        authService.register(new RegisterRequest(email, "longPassword"));
        
        assertTrue(userRepository.findByEmail(email).isPresent());
        verifyNoInteractions(mailSender);
        
        outboxRelay.relay();
        
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(10_000)).send(sent.capture());
        assertArrayEquals(new String[]{email}, sent.getValue().getTo());
        assertTrue(sent.getValue().getText().contains("/verify?token="), sent.getValue().getText());
    }
    
    @Test
    @DisplayName("Tries again when the mail server fails for a moment")
    void retriesFailedMail() {
        doThrow(new MailSendException("server is down")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        
        authService.register(new RegisterRequest(email, "longPassword"));
        outboxRelay.relay();
        
        verify(mailSender, timeout(10_000).times(2)).send(any(SimpleMailMessage.class));
    }
    
    @Test
    @DisplayName("Keeps an email that cannot be sent in the dead-letter queue")
    void keepsUndeliverableMail() {
        doThrow(new MailSendException("server is down")).when(mailSender).send(any(SimpleMailMessage.class));
        
        authService.register(new RegisterRequest(email, "longPassword"));
        outboxRelay.relay();
        
        assertNotNull(rabbitTemplate.receive(RabbitMqNames.MAIL_DLQ, 10_000));
    }
}

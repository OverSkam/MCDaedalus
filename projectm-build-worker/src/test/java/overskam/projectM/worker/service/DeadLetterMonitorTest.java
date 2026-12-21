package overskam.projectM.worker.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import overskam.projectM.common.mq.RabbitMqNames;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class DeadLetterMonitorTest {
    
    private final AmqpAdmin admin = mock(AmqpAdmin.class);
    
    @Test
    @DisplayName("Reports only queues that hold messages")
    void reportsWaitingMessages(CapturedOutput output) {
        when(admin.getQueueInfo(RabbitMqNames.COMPILE_DLQ)).thenReturn(new QueueInformation(RabbitMqNames.COMPILE_DLQ, 2, 0));
        when(admin.getQueueInfo(RabbitMqNames.CLEANUP_DLQ)).thenReturn(new QueueInformation(RabbitMqNames.CLEANUP_DLQ, 0, 0));
        
        new DeadLetterMonitor(admin).reportDeadLetters();
        
        assertTrue(output.getOut().contains("2 message(s) are waiting in " + RabbitMqNames.COMPILE_DLQ));
        assertFalse(output.getOut().contains(RabbitMqNames.CLEANUP_DLQ));
    }
    
    @Test
    @DisplayName("Survives a broker outage")
    void survivesBrokerOutage() {
        when(admin.getQueueInfo(any())).thenThrow(new AmqpConnectException(null));
        
        assertDoesNotThrow(() -> new DeadLetterMonitor(admin).reportDeadLetters());
    }
}

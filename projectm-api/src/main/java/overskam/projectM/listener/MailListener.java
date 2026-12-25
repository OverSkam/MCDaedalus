package overskam.projectM.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.dto.MailMessage;

/**
 * Talks to the mail server outside of any request. A failure is retried and then goes to the
 * dead-letter queue. Delivery is at least once, so a rare duplicate email is possible.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MailListener {
    private final JavaMailSender mailSender;
    
    @Value("${app.mail.from}")
    private String from;
    
    @RabbitListener(queues = RabbitMqNames.MAIL_QUEUE)
    public void onMail(MailMessage mail) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(mail.to());
        message.setSubject(mail.subject());
        message.setText(mail.text());
        
        mailSender.send(message);
        log.info("Email \"{}\" was sent", mail.subject());
    }
}

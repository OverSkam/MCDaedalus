package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import overskam.projectM.common.mq.RabbitMqNames;
import overskam.projectM.dto.MailMessage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;


/**
 * Writes emails into the outbox. Sending them within the request would keep a database connection
 * busy for as long as the mail server takes to answer.
 */
@Service
@RequiredArgsConstructor
public class EmailService {
    private final OutboxService outboxService;
    
    @Value("${app.mail.verification-url}")
    private String verifyBaseUrl;
    
    @Value("${app.mail.password-reset-url}")
    private String resetPasswordUrl;
    
    public void sendPasswordResetEmail(String to, String token) {
        enqueue(to, "Reset your password", """
                Someone asked to reset the password of your ProjectM account.

                Reset your password:
                %s

                This link expires in 30 minutes.
                """.formatted(link(resetPasswordUrl, token)));
    }
    
    public void sendAlreadyRegisteredEmail(String to) {
        enqueue(to, "You already have a ProjectM account", """
                Someone tried to register a ProjectM account with this email, but you already have one.

                If it was you, log in as usual, or reset your password if you forgot it.
                If it was not you, no action is needed.
                """);
    }
    
    public void sendVerificationEmail(String to, String token) {
        enqueue(to, "Verify your ProjectM account", """
                Welcome to ProjectM.

                Verify your email:
                %s

                This link expires in 30 minutes.
                """.formatted(link(verifyBaseUrl, token)));
    }
    
    private void enqueue(String to, String subject, String text) {
        outboxService.enqueue(
                RabbitMqNames.MAIL_EXCHANGE,
                RabbitMqNames.MAIL_SEND_ROUTING_KEY,
                new MailMessage(to, subject, text)
        );
    }
    
    private static String link(String baseUrl, String token) {
        return baseUrl + "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }
}

package overskam.projectM.dto;

public record MailMessage(String to, String subject, String text) {
    // The text holds a link that works like a password, so it must not end up in a log
    @Override
    public String toString() {
        return "MailMessage[subject=" + subject + "]";
    }
}

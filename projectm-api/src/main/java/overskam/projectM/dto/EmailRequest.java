package overskam.projectM.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import overskam.projectM.util.EmailNormalizer;

public record EmailRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email should be valid")
        String email
) {
    public EmailRequest {
        email = EmailNormalizer.normalize(email);
    }
}

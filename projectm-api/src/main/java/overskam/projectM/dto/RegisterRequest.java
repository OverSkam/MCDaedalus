package overskam.projectM.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.Length;
import overskam.projectM.validation.MaxBytes;
import overskam.projectM.util.EmailNormalizer;

public record RegisterRequest (
        @NotBlank(message = "Email is required")
        @Email(message = "Email should be valid")
        String email,

        @NotBlank(message = "Password is required")
        @Length(min = 8,
                message = "Password should be at least 8 characters"
        )
        @MaxBytes(value = 72, message = "Password should be at most 72 bytes")
        String password
) {
    public RegisterRequest {
        email = EmailNormalizer.normalize(email);
    }
}

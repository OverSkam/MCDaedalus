package overskam.projectM.dto;

import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.Length;
import overskam.projectM.validation.MaxBytes;

public record PasswordResetRequest(
        @NotBlank(message = "Password is required")
        @Length(min = 8,
                message = "Password should be at least 8 characters"
        )
        @MaxBytes(value = 72, message = "Password should be at most 72 bytes")
        String password,
        
        @NotBlank
        String token
) {
}

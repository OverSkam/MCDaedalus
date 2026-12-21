package overskam.projectM.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RegisterRequestTest {
    
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    
    @Test
    @DisplayName("Accepts a password of exactly 72 bytes and refuses one byte more")
    void limitsPasswordToWhatBcryptCanHash() {
        assertTrue(validator.validate(new RegisterRequest("a@test.com", "a".repeat(72))).isEmpty());
        assertFalse(validator.validate(new RegisterRequest("a@test.com", "a".repeat(73))).isEmpty());
    }
    
    @Test
    @DisplayName("Counts bytes, not characters")
    void countsBytesInsteadOfCharacters() {
        assertFalse(validator.validate(new RegisterRequest("a@test.com", "ї".repeat(37))).isEmpty());
    }
}

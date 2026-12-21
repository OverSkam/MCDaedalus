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
    
    @Test
    @DisplayName("Treats letter case and surrounding spaces in an email as insignificant")
    void normalizesEmail() {
        assertEquals("user@test.com", new RegisterRequest(" User@Test.COM ", "longPassword").email());
        assertEquals("user@test.com", new LoginRequest("USER@test.com", "longPassword").email());
        assertEquals("user@test.com", new EmailRequest("User@test.com").email());
    }
}

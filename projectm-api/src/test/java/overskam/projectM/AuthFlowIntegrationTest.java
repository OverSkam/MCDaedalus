package overskam.projectM;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import overskam.projectM.model.User;
import overskam.projectM.repository.jpa.UserRepository;
import overskam.projectM.service.EmailService;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
@AutoConfigureMockMvc
class AuthFlowIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private MockMvc mockMvc;
    
    @MockitoBean
    private EmailService emailService;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private PasswordEncoder passwordEncoder;
    
    @Test
    @DisplayName("Logs in and uses the token to reach a protected endpoint")
    void logsInAndReachesProtectedEndpoint() throws Exception {
        String token = createAndLogin();
        
        mockMvc.perform(get("/api/v1/projects").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").doesNotExist());
    }
    
    @Test
    @DisplayName("Rejects the old token after logging out everywhere")
    void rejectsOldTokenAfterLogoutAll() throws Exception {
        String token = createAndLogin();
        
        mockMvc.perform(post("/api/v1/auth/logout-all").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        
        mockMvc.perform(get("/api/v1/projects").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Token revoked"));
    }
    
    private void saveUser(String email, boolean enabled) {
        User user = new User();
        user.setPassword(passwordEncoder.encode("longPassword"));
        user.setEmail(email);
        user.setEnabled(enabled);
        userRepository.save(user);
    }
    
    private static String credentials(String email, String password) {
        return """
                {
                "email": "%s",
                "password": "%s"
                }
                """.formatted(email, password);
    }
    
    private String createAndLogin() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        saveUser(email, true);
        
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, "longPassword")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        
        return JsonPath.read(body, "$.data.token");
    }
    
    @Test
    @DisplayName("Publishes health without requiring a login")
    void publishesHealthWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(jsonPath("$.status").exists())
                .andExpect(header().exists("X-Request-Id"));
    }
    
    @Test
    @DisplayName("Lets a client with a dead token log in again")
    void logsInWithDeadTokenAttached() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        saveUser(email, true);
        
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("Authorization", "Bearer not.a.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, "longPassword")))
                .andExpect(status().isOk());
    }
    
    @Test
    @DisplayName("Tells an unverified account from a missing one only to who knows the password")
    void hidesUnverifiedAccountFromStrangers() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        saveUser(email, false);
        
        login(email, "wrongPassword")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login(UUID.randomUUID() + "@test.com", "wrongPassword").andExpect(status().isUnauthorized());
        login(email, "longPassword")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
    }
    
    @Test
    @DisplayName("Answers the same for a free and for a taken email")
    void hidesTakenEmailOnRegistration() throws Exception {
        String taken = UUID.randomUUID() + "@test.com";
        saveUser(taken, true);
        
        String takenAnswer = register(taken);
        String freeAnswer = register(UUID.randomUUID() + "@test.com");
        
        assertEquals(freeAnswer, takenAnswer);
        verify(emailService).sendAlreadyRegisteredEmail(taken);
        verify(emailService, never()).sendVerificationEmail(eq(taken), any());
    }
    
    @Test
    @DisplayName("Stops password guessing for one account without blocking other accounts")
    void limitsLoginAttempts() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        saveUser(email, true);
        
        for (int i = 0; i < 10; i++)
            login(email, "wrongPassword").andExpect(status().isUnauthorized());
        
        login(email, "longPassword")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        createAndLogin();
    }
    
    @Test
    @DisplayName("Limits mail to one address, whether or not the account exists")
    void limitsMailPerAddress() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        
        for (int i = 0; i < 3; i++)
            forgotPassword(email).andExpect(status().isOk());
        
        forgotPassword(email.toUpperCase()).andExpect(status().isTooManyRequests());
    }
    
    private ResultActions forgotPassword(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\"}".formatted(email)));
    }
    
    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, password)));
    }
    
    private String register(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, "longPassword")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}

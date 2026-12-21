package overskam.projectM.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import overskam.projectM.AbstractIntegrationTest;
import overskam.projectM.dto.LoginResponse;
import overskam.projectM.model.User;
import overskam.projectM.repository.jpa.UserRepository;
import overskam.projectM.util.JwtUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
class SessionServiceTest extends AbstractIntegrationTest {
    
    @Autowired
    private SessionService sessionService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private JdbcTemplate jdbc;
    
    private User user;
    
    @BeforeEach
    void createUser() {
        user = new User();
        user.setEmail(UUID.randomUUID() + "@test.com");
        user.setPassword("encoded");
        userRepository.save(user);
    }
    
    @Test
    @DisplayName("Gives a new pair of tokens and retires the old refresh token")
    void rotatesRefreshToken() {
        LoginResponse first = sessionService.open(user);
        LoginResponse second = sessionService.refresh(first.refreshToken());
        
        assertNotEquals(first.refreshToken(), second.refreshToken());
        assertEquals(user.getId(), jwtUtil.parse(second.token()).userId());
        assertRefused(first.refreshToken());
        assertDoesNotThrow(() -> sessionService.refresh(second.refreshToken()));
    }
    
    @Test
    @DisplayName("Closes the session when an old refresh token shows up again")
    void closesSessionOnReuse() {
        LoginResponse first = sessionService.open(user);
        LoginResponse second = sessionService.refresh(first.refreshToken());
        jdbc.update("UPDATE user_sessions SET rotated_at = rotated_at - INTERVAL '1 minute' WHERE user_id = ?", user.getId());
        
        assertRefused(first.refreshToken());
        assertRefused(second.refreshToken());
    }
    
    @Test
    @DisplayName("Only one of several concurrent refreshes wins")
    void onlyOneConcurrentRefreshWins() throws Exception {
        String token = sessionService.open(user).refreshToken();
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        
        try (ExecutorService pool = Executors.newFixedThreadPool(5)) {
            for (int i = 0; i < 5; i++)
                results.add(pool.submit(() -> {
                    gate.await();
                    try {
                        sessionService.refresh(token);
                        return true;
                    } catch (BadCredentialsException e) {
                        return false;
                    }
                }));
            gate.countDown();
        }
        
        int won = 0;
        for (Future<Boolean> result : results)
            if (result.get()) won++;
        assertEquals(1, won);
    }
    
    @Test
    @DisplayName("Logging out closes one session and leaves the others")
    void closesOnlyOneSession() {
        LoginResponse laptop = sessionService.open(user);
        LoginResponse phone = sessionService.open(user);
        
        sessionService.close(laptop.refreshToken());
        
        assertRefused(laptop.refreshToken());
        assertDoesNotThrow(() -> sessionService.refresh(phone.refreshToken()));
    }
    
    @Test
    @DisplayName("Logging out everywhere closes every session")
    void closesAllSessions() {
        LoginResponse laptop = sessionService.open(user);
        LoginResponse phone = sessionService.open(user);
        
        sessionService.revokeAll(user.getId());
        
        assertRefused(laptop.refreshToken());
        assertRefused(phone.refreshToken());
    }
    
    @Test
    @DisplayName("Refuses an expired refresh token")
    void refusesExpiredToken() {
        LoginResponse session = sessionService.open(user);
        jdbc.update("UPDATE user_sessions SET expires_at = now() - INTERVAL '1 day' WHERE user_id = ?", user.getId());
        
        assertRefused(session.refreshToken());
    }
    
    private void assertRefused(String refreshToken) {
        assertThrowsExactly(BadCredentialsException.class, () -> sessionService.refresh(refreshToken));
    }
}

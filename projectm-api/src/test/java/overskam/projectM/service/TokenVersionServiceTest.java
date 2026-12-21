package overskam.projectM.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import overskam.projectM.AbstractIntegrationTest;
import overskam.projectM.model.User;
import overskam.projectM.repository.jpa.UserRepository;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
class TokenVersionServiceTest extends AbstractIntegrationTest {
    
    @Autowired
    private TokenVersionService tokenVersionService;
    @MockitoSpyBean
    private UserRepository userRepository;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private TransactionTemplate transactionTemplate;
    
    private UUID userId;
    
    @BeforeEach
    void createUser() {
        User user = new User();
        user.setEmail(UUID.randomUUID() + "@test.com");
        user.setPassword("encoded");
        userId = userRepository.save(user).getId();
    }
    
    @Test
    @DisplayName("A bump is visible at once, although the old version was cached")
    void bumpReplacesCachedVersion() {
        assertEquals(0, tokenVersionService.getCurrentVersion(userId));
        
        tokenVersionService.bumpVersion(userId);
        
        assertEquals("1", redis.opsForValue().get("user:tv:" + userId));
        assertEquals(1, tokenVersionService.getCurrentVersion(userId));
    }
    
    @Test
    @DisplayName("A slow reader cannot put the revoked version back into the cache")
    void slowReaderDoesNotRestoreOldVersion() {
        doAnswer(invocation -> {
            // The reader has loaded version 0, and the revocation happens before it reaches the cache
            redis.opsForValue().set("user:tv:" + userId, "1");
            return Optional.of(0L);
        }).when(userRepository).findTokenVersionById(userId);
        
        assertEquals(1, tokenVersionService.getCurrentVersion(userId));
        assertEquals("1", redis.opsForValue().get("user:tv:" + userId));
    }
    
    @Test
    @DisplayName("A rolled back bump changes nothing")
    void rolledBackBumpIsNotCached() {
        tokenVersionService.getCurrentVersion(userId);
        
        transactionTemplate.executeWithoutResult(status -> {
            tokenVersionService.bumpVersion(userId);
            status.setRollbackOnly();
        });
        
        assertEquals(0, tokenVersionService.getCurrentVersion(userId));
    }
    
    @Test
    @DisplayName("A cached version expires within ten minutes")
    void cacheIsShortLived() {
        tokenVersionService.getCurrentVersion(userId);
        
        long ttl = redis.getExpire("user:tv:" + userId, TimeUnit.SECONDS);
        assertTrue(ttl > 0 && ttl <= 600, "ttl was " + ttl);
    }
}

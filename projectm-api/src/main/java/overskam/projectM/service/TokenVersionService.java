package overskam.projectM.service;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import overskam.projectM.exception.NotFoundException;
import overskam.projectM.repository.jpa.UserRepository;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@AllArgsConstructor
public class TokenVersionService {
    private static final String KEY_PREFIX = "user:tv:";
    
    /**
     * Upper bound on how long a revoked token can survive if Redis was unreachable during the revocation.
     */
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);
    
    /**
     * Versions only grow, so the cache never accepts a lower one. A slow reader that loaded the
     * old version before a revocation therefore cannot put it back afterwards.
     */
    private static final RedisScript<Long> SET_IF_NEWER = new DefaultRedisScript<>("""
            local cached = tonumber(redis.call('GET', KEYS[1]))
            if cached and cached > tonumber(ARGV[1]) then
                return cached
            end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return tonumber(ARGV[1])
            """, Long.class);
    
    private final UserRepository userRepository;
    private final StringRedisTemplate redis;
    
    public long getCurrentVersion(UUID userId) {
        try {
            String cached = redis.opsForValue().get(KEY_PREFIX + userId);
            if (cached != null)
                return Long.parseLong(cached);
        } catch (DataAccessException e) {
            log.warn("Redis unavailable on read for userId={}, falling back to DB", userId, e);
            return loadVersion(userId);
        }
        
        return cache(userId, loadVersion(userId));
    }
    
    @Transactional
    public void bumpVersion(UUID userId) {
        if (userRepository.incrementTokenVersion(userId) == 0)
            throw new NotFoundException("User not found");
        
        // The update holds the row lock, so this is exactly the version the update produced
        long version = loadVersion(userId);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache(userId, version);
                log.info("Bumped tokenVersion for userId={}", userId);
            }
        });
    }
    
    private long cache(UUID userId, long version) {
        try {
            Long newest = redis.execute(SET_IF_NEWER, List.of(KEY_PREFIX + userId),
                    Long.toString(version), Long.toString(CACHE_TTL.toMillis()));
            return newest == null ? version : newest;
        } catch (DataAccessException e) {
            log.error("Could not cache tokenVersion for userId={}; a stale value may live up to {}", userId, CACHE_TTL, e);
            return version;
        }
    }
    
    private long loadVersion(UUID userId) {
        return userRepository.findTokenVersionById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }
}

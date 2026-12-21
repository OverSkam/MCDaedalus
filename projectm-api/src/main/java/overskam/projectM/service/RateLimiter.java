package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import overskam.projectM.config.RateLimitProperties.Rule;
import overskam.projectM.exception.TooManyRequestsException;

import java.util.List;

/**
 * Fixed-window counters in Redis. When Redis is down requests are let through: a broken cache
 * should not lock every user out.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateLimiter {
    private static final String KEY_PREFIX = "rate:";
    
    /**
     * Counts the request and returns how many milliseconds are left to wait, or 0 when it is allowed.
     * One script, so a counter can never be left without an expiry.
     */
    private static final RedisScript<Long> HIT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            if count > tonumber(ARGV[1]) then
                return redis.call('PTTL', KEYS[1])
            end
            return 0
            """, Long.class);
    
    private final StringRedisTemplate redis;
    
    public void check(String action, String subject, Rule rule) {
        Long waitMs;
        try {
            waitMs = redis.execute(HIT, List.of(KEY_PREFIX + action + ":" + subject),
                    Integer.toString(rule.limit()), Long.toString(rule.window().toMillis()));
        } catch (DataAccessException e) {
            log.error("Rate limit for {} was not checked, redis is unavailable", action, e);
            return;
        }
        
        if (waitMs != null && waitMs > 0) {
            log.warn("Rate limit exceeded for {}", action);
            throw new TooManyRequestsException("Too many requests, try again later", Math.ceilDiv(waitMs, 1000));
        }
    }
}

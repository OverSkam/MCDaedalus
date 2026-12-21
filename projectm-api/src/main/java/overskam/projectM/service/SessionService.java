package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.dto.LoginResponse;
import overskam.projectM.model.User;
import overskam.projectM.model.UserSession;
import overskam.projectM.repository.jpa.UserRepository;
import overskam.projectM.repository.jpa.UserSessionRepository;
import overskam.projectM.util.JwtUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {
    /**
     * Two browser tabs can refresh with the same token at once. The loser is refused, but within
     * this window it is not mistaken for a thief.
     */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(30);
    
    private final UserSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final TokenVersionService tokenVersionService;
    private final JwtUtil jwtUtil;
    private final SecureRandom random = new SecureRandom();
    
    @Value("${app.jwt.refresh-ttl}")
    private Duration refreshTtl;
    
    @Transactional
    public LoginResponse open(User user) {
        LocalDateTime now = LocalDateTime.now();
        sessionRepository.deleteExpiredOfUser(user.getId(), now);
        
        String refreshToken = newToken();
        UserSession session = new UserSession();
        session.setUserId(user.getId());
        session.setTokenHash(hash(refreshToken));
        session.setExpiresAt(now.plus(refreshTtl));
        sessionRepository.save(session);
        
        return new LoginResponse(accessToken(user), refreshToken);
    }
    
    // The session of a stolen token has to stay deleted although the request itself fails
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public LoginResponse refresh(String refreshToken) {
        LocalDateTime now = LocalDateTime.now();
        String oldHash = hash(refreshToken);
        String newToken = newToken();
        String newHash = hash(newToken);
        
        if (sessionRepository.rotate(oldHash, newHash, now, now.plus(refreshTtl)) == 0) {
            sessionRepository.findByPreviousTokenHash(oldHash)
                    .filter(session -> session.getRotatedAt().isBefore(now.minus(REUSE_GRACE)))
                    .ifPresent(session -> {
                        log.warn("Refresh token reuse, closing the session of user with id: {}", session.getUserId());
                        sessionRepository.delete(session);
                    });
            throw new BadCredentialsException("Invalid refresh token");
        }
        
        UUID userId = sessionRepository.findByTokenHash(newHash).orElseThrow().getUserId();
        return new LoginResponse(accessToken(userRepository.findById(userId).orElseThrow()), newToken);
    }
    
    @Transactional
    public void close(String refreshToken) {
        sessionRepository.deleteByAnyTokenHash(hash(refreshToken));
    }
    
    /**
     * Invalidates every access token and every refresh token of the user.
     */
    @Transactional
    public void revokeAll(UUID userId) {
        tokenVersionService.bumpVersion(userId);
        sessionRepository.deleteAllOfUser(userId);
    }
    
    private String accessToken(User user) {
        return jwtUtil.generateToken(user.getEmail(), user.getId(), user.getTokenVersion());
    }
    
    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    
    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

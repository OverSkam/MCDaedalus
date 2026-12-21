package overskam.projectM.repository.jpa;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import overskam.projectM.model.UserSession;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
    Optional<UserSession> findByPreviousTokenHash(String previousTokenHash);
    
    Optional<UserSession> findByTokenHash(String tokenHash);
    
    /**
     * Swaps the token only if it is still the current one, so two concurrent refreshes cannot both win.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE UserSession s
           SET s.previousTokenHash = s.tokenHash,
               s.tokenHash = :newHash,
               s.rotatedAt = :now,
               s.expiresAt = :expiresAt,
               s.lastModifiedDate = :now
         WHERE s.tokenHash = :oldHash AND s.expiresAt > :now
        """)
    int rotate(@Param("oldHash") String oldHash,
               @Param("newHash") String newHash,
               @Param("now") LocalDateTime now,
               @Param("expiresAt") LocalDateTime expiresAt);
    
    @Modifying
    @Query("DELETE FROM UserSession s WHERE s.tokenHash = :hash OR s.previousTokenHash = :hash")
    void deleteByAnyTokenHash(@Param("hash") String hash);
    
    @Modifying
    @Query("DELETE FROM UserSession s WHERE s.userId = :userId")
    void deleteAllOfUser(@Param("userId") UUID userId);
    
    @Modifying
    @Query("DELETE FROM UserSession s WHERE s.userId = :userId AND s.expiresAt <= :now")
    void deleteExpiredOfUser(@Param("userId") UUID userId, @Param("now") LocalDateTime now);
}

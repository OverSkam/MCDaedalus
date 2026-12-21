package overskam.projectM.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import overskam.projectM.common.model.AbstractModel;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One logged-in device. Its refresh token changes on every use.
 */
@Data
@Entity
@EqualsAndHashCode(callSuper = true)
@Table(name = "user_sessions")
public class UserSession extends AbstractModel {
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;
    
    @Column(name = "previous_token_hash", length = 64)
    private String previousTokenHash;
    
    @Column(name = "rotated_at")
    private LocalDateTime rotatedAt;
    
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;
}

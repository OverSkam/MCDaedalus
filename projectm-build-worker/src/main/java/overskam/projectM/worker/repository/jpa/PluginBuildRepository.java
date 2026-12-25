package overskam.projectM.worker.repository.jpa;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.common.model.PluginBuild;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface PluginBuildRepository extends JpaRepository<PluginBuild, UUID> {
    List<PluginBuild> findByProjectId(String projectId);
    
    /**
     * Builds whose JAR may be removed: old ones, except the newest JAR of every project.
     */
    @Query("""
        SELECT b FROM PluginBuild b
         WHERE b.artifactKey IS NOT NULL AND b.createDate < :threshold
           AND EXISTS (SELECT 1 FROM PluginBuild newer
                        WHERE newer.projectId = b.projectId
                          AND newer.artifactKey IS NOT NULL
                          AND newer.createDate > b.createDate)
         ORDER BY b.createDate
        """)
    List<PluginBuild> findWithExpiredArtifact(@Param("threshold") LocalDateTime threshold, Limit limit);
    
    // The modification time stays as it is, clients see it as the time the build finished
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("UPDATE PluginBuild b SET b.artifactKey = NULL WHERE b.id = :id")
    void forgetArtifact(@Param("id") UUID id);
    
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE PluginBuild b
           SET b.status = :to, b.attempt = b.attempt + 1, b.lastModifiedDate = CURRENT_TIMESTAMP
         WHERE b.id = :id AND b.status = :from AND b.attempt < :maxAttempts
        """)
    int claim(@Param("id") UUID id,
              @Param("from") BuildStatus from,
              @Param("to") BuildStatus to,
              @Param("maxAttempts") int maxAttempts);
    
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE PluginBuild b
           SET b.status = :to, b.lastModifiedDate = CURRENT_TIMESTAMP
         WHERE b.id = :id AND b.attempt = :attempt AND b.status = :from
        """)
    int release(@Param("id") UUID id,
                @Param("attempt") int attempt,
                @Param("from") BuildStatus from,
                @Param("to") BuildStatus to);
    
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE PluginBuild b
           SET b.status = :to, b.errorMessage = :reason, b.lastModifiedDate = CURRENT_TIMESTAMP
         WHERE b.id = :id AND b.status = :from
        """)
    int failIfCurrent(@Param("id") UUID id,
                      @Param("from") BuildStatus from,
                      @Param("to") BuildStatus to,
                      @Param("reason") String reason);
    
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE PluginBuild b
           SET b.status = :to, b.errorMessage = :reason, b.lastModifiedDate = CURRENT_TIMESTAMP
         WHERE b.status = :from AND b.lastModifiedDate < :threshold
        """)
    int failStale(@Param("from") BuildStatus from,
                  @Param("to") BuildStatus to,
                  @Param("reason") String reason,
                  @Param("threshold") LocalDateTime threshold);
    
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE PluginBuild b
           SET b.status = :to,
               b.artifactKey = :artifactKey,
               b.errorMessage = :errorMessage,
               b.errorDetails = :errorDetails,
               b.lastModifiedDate = CURRENT_TIMESTAMP
         WHERE b.id = :id AND b.attempt = :attempt AND b.status = :from
        """)
    int finish(@Param("id") UUID id,
               @Param("attempt") int attempt,
               @Param("from") BuildStatus from,
               @Param("to") BuildStatus to,
               @Param("artifactKey") String artifactKey,
               @Param("errorMessage") String errorMessage,
               @Param("errorDetails") String errorDetails);
}

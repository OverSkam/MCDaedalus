package overskam.projectM.common.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The project as it was when its build was requested. The worker compiles this copy, so changes made
 * while the build waits in the queue do not get into it. Removed after the build, or by a TTL index.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = BuildSnapshot.COLLECTION)
public class BuildSnapshot {
    public static final String COLLECTION = "build_snapshots";
    
    @Id
    private UUID buildId;
    
    private String projectName;
    private Map<String, Object> projectData;
    private Instant createdAt;
}

package overskam.projectM.common.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import overskam.projectM.common.enums.BuildStatus;

import java.util.UUID;

@Data
@Entity
@Table(name = "plugin_builds")
@EqualsAndHashCode(callSuper = true)
public class PluginBuild extends AbstractModel {
    @Column(name = "project_id", nullable = false)
    private String projectId;
    
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;
    
    /**
     * Revision of the project this build was made from. Null for builds older than this column.
     */
    @Column(name = "project_revision")
    private Long projectRevision;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private BuildStatus status = BuildStatus.QUEUED;
    
    @Column(name = "attempt", nullable = false)
    private int attempt;
    
    @Column(name = "artifact_key")
    private String artifactKey;
    
    @Column(name = "error_message", length = 2000)
    private String errorMessage;
    
    /**
     * Validation reports as a JSON array. Never truncated, so it always parses.
     */
    @Column(name = "error_details", columnDefinition = "text")
    private String errorDetails;
}

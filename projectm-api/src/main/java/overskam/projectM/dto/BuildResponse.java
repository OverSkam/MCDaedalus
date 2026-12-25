package overskam.projectM.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.common.model.PluginBuild;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * @param projectRevision revision of the project the build was made from, null for old builds
 * @param errorMessage text for a person; for failed validation it still carries the report list as
 *                     a JSON string, because that is what existing clients parse
 * @param errorDetails the same report list as real JSON, or null when the failure is not about validation
 */
public record BuildResponse (
        UUID id,
        String projectId,
        Long projectRevision,
        BuildStatus status,
        String artifactKey,
        String errorMessage,
        @JsonRawValue
        @Schema(type = "array", implementation = Object.class)
        String errorDetails,
        LocalDateTime createdAt,
        LocalDateTime finishedAt
) {
    public static BuildResponse from(PluginBuild build) {
        return new BuildResponse(
                build.getId(),
                build.getProjectId(),
                build.getProjectRevision(),
                build.getStatus(),
                build.getArtifactKey(),
                build.getErrorMessage() != null ? build.getErrorMessage() : build.getErrorDetails(),
                build.getErrorDetails(),
                build.getCreateDate(),
                isFinished(build.getStatus()) ? build.getLastModifiedDate() : null
        );
    }
    
    private static boolean isFinished(BuildStatus status) {
        return status == BuildStatus.SUCCESS || status == BuildStatus.FAILED;
    }
}

package overskam.projectM.controller;

import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import overskam.projectM.dto.*;
import overskam.projectM.model.CustomUserDetails;
import overskam.projectM.service.ProjectService;

import java.util.List;
import java.util.SequencedMap;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/projects")
@AllArgsConstructor
public class ProjectController {
    private final ProjectService projectService;
    
    @GetMapping
    public ResponseEntity<ApiResponse<Page<ProjectNameResponse>>> getProjectsList(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDirection
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to get his projects list...", userId);
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Projects list was fetched successfully",
                        projectService.getProjectsList(userId, page, size, sortBy, sortDirection)
                )
        );
    }
    
    @GetMapping("/{projectId}")
    public ResponseEntity<ApiResponse<ProjectResponse>> getProject(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to get his project with id: {}", userId, projectId);
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Project was fetched successfully",
                        projectService.getProject(userId, projectId)
                )
        );
    }
    
    @PostMapping
    public ResponseEntity<ApiResponse<ProjectCreatedResponse>> createProject(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestBody @Valid ProjectCreationRequest projectCreationRequest
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to create new project", userId);
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "New project was created successfully",
                        projectService.createProject(userId, projectCreationRequest.name())
                )
        );
    }
    
    @PatchMapping("/{projectId}/metadata")
    public ResponseEntity<ApiResponse<ProjectRevisionResponse>> updateProjectsMetadata(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @RequestBody @Valid ProjectMetadataRequest projectMetadataRequest
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to update metadata of project with id: {}", userId, projectId);
        Long newRevision = projectService.updateProjectMetadata(userId, projectId, projectMetadataRequest);
        return ResponseEntity.ok(new ApiResponse<>(
                "Projects metadata was updated successfully", new ProjectRevisionResponse(newRevision)));
    }
    
    @PatchMapping("/{projectId}/data")
    public ResponseEntity<ApiResponse<ProjectRevisionResponse>> updateProjectsData(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @RequestParam(required = false) Long revision,
            @RequestBody List<SequencedMap<String, Object>> patch
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to update data of project with id: {}", userId, projectId);
        Long newRevision = projectService.updateProjectData(userId, projectId, patch, revision);
        return ResponseEntity.ok(new ApiResponse<>(
                "Projects data was updated successfully", new ProjectRevisionResponse(newRevision)));
    }
    
    @PutMapping("/{projectId}/data")
    public ResponseEntity<ApiResponse<ProjectRevisionResponse>> replaceProjectData(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @RequestParam(required = false) Long revision,
            @RequestBody @Valid ReplaceProjectDataRequest dataRequest
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to replace project data of project with id: {}", userId, projectId);
        Long newRevision = projectService.replaceProjectData(userId, projectId, dataRequest, revision);
        return ResponseEntity.ok(new ApiResponse<>(
                "Projects data was updated successfully", new ProjectRevisionResponse(newRevision)));
    }
    
    @DeleteMapping("/{projectId}")
    public ResponseEntity<ApiResponse<Void>> deleteProject(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId
    ) {
        UUID userId = principal.getUser().getId();
        log.info("User with id: {} is trying to delete his project with id: {}", userId, projectId);
        projectService.deleteProject(userId, projectId);
        return ResponseEntity.ok(new ApiResponse<>("Project was deleted successfully", null));
    }
}

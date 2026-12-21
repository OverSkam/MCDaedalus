package overskam.projectM.controller;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import overskam.projectM.dto.ApiResponse;
import overskam.projectM.dto.ArtifactResponse;
import overskam.projectM.dto.BuildQueuedResponse;
import overskam.projectM.dto.BuildResponse;
import overskam.projectM.model.CustomUserDetails;
import overskam.projectM.service.PluginBuildService;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/projects")
@AllArgsConstructor
public class BuildController {
    private final PluginBuildService pluginBuildService;
    
    @GetMapping("/{projectId}/builds")
    public ResponseEntity<ApiResponse<Page<BuildResponse>>> getBuilds(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDirection
    ) {
        log.info("User is trying to get all his builds");
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Project builds was fetched successfully",
                        pluginBuildService.getBuilds(principal.getUser().getId(), projectId, page, size, sortBy, sortDirection)
                )
        );
    }
    
    @GetMapping("/{projectId}/builds/{buildId}")
    public ResponseEntity<ApiResponse<BuildResponse>> getBuild(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @PathVariable UUID buildId
    ) {
        log.info("User is trying to get build with id: {}", buildId);
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Build was fetched successfully",
                        pluginBuildService.getBuild(principal.getUser().getId(), projectId, buildId)
                )
        );
    }
    
    @PostMapping("/{projectId}/compile")
    public ResponseEntity<ApiResponse<BuildQueuedResponse>> compile(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId
    ) {
        log.info("User is trying to compile project with id: {}", projectId);
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Compile task was queued",
                        pluginBuildService.buildProject(principal.getUser().getId(), projectId)
                )
        );
    }
    
    @GetMapping("/{projectId}/builds/{buildId}/artifact")
    public ResponseEntity<ApiResponse<ArtifactResponse>> getArtifact(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable String projectId,
            @PathVariable UUID buildId
    ) {
        log.info("User is trying to get an artifact link from build with id: {}", buildId);
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "Artifact link was fetched successfully",
                        pluginBuildService.getArtifact(principal.getUser().getId(), projectId, buildId)
                )
        );
    }
}

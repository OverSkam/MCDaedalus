package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.common.dto.CompileTaskMessage;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.config.RateLimitProperties;
import overskam.projectM.dto.ArtifactResponse;
import overskam.projectM.dto.BuildQueuedResponse;
import overskam.projectM.dto.BuildResponse;
import overskam.projectM.enums.ErrorCode;
import overskam.projectM.exception.ConflictException;
import overskam.projectM.exception.NotFoundException;
import overskam.projectM.exception.OwnershipException;
import overskam.projectM.common.model.BuildSnapshot;
import overskam.projectM.common.model.PluginBuild;
import overskam.projectM.common.model.Project;
import overskam.projectM.repository.jpa.PluginBuildRepository;
import overskam.projectM.repository.mongo.BuildSnapshotRepository;
import overskam.projectM.repository.mongo.ProjectRepository;
import overskam.projectM.util.SortingUtil;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PluginBuildService {
    private final BuildQueuePublisher buildQueuePublisher;
    private final ProjectRepository projectRepository;
    private final PluginBuildRepository buildRepository;
    private final BuildSnapshotRepository snapshotRepository;
    private final S3Presigner presigner;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;
    
    private static final int MAX_PAGE_SIZE = 100;
    
    @Value("${app.storage.bucket}")
    private String bucket;
    
    @Value("${app.storage.link-ttl-minutes}")
    private long linkTtlMinutes;
    
    public Page<BuildResponse> getBuilds(UUID userId, String projectId, int page, int size, String sortBy, String sortDirection) {
        Sort sort = SortingUtil.forBuilds(sortBy, sortDirection);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(0, page);
        Page<BuildResponse> builds = buildRepository.findByProjectIdAndOwnerId(
                        projectId, userId, PageRequest.of(safePage, safeSize, sort))
                .map(BuildResponse::from);
        log.info("Builds for project with id: {} was fetched successfully", projectId);
        return builds;
    }
    
    public BuildResponse getBuild(UUID userId, String projectId, UUID buildId) {
        PluginBuild build = fetchOrThrow(userId, projectId, buildId);
        log.info("Build with id: {} was fetched successfully", buildId);
        
        return BuildResponse.from(build);
    }
    
    @Transactional
    public BuildQueuedResponse buildProject(UUID userId, String projectId) {
        Project project = projectRepository.findById(projectId)
                .filter(found -> found.getOwnerId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Project not found"));
        
        if (buildRepository.existsByProjectIdAndStatusIn(projectId, List.of(BuildStatus.QUEUED, BuildStatus.RUNNING)))
            throw buildInProgress();
        
        rateLimiter.check("build", userId.toString(), limits.buildsPerUser());
        
        PluginBuild build = new PluginBuild();
        build.setProjectId(projectId);
        build.setOwnerId(userId);
        build.setProjectRevision(project.getRevision());
        try {
            buildRepository.saveAndFlush(build);
        } catch (DataIntegrityViolationException e) {
            // Two requests passed the check above together, the unique index let only one through
            throw buildInProgress();
        }
        
        // Mongo is not part of the transaction. If the rest fails, the TTL index removes the copy
        snapshotRepository.save(new BuildSnapshot(
                build.getId(), project.getName(), project.getProjectData(), Instant.now()));
        
        buildQueuePublisher.publish(new CompileTaskMessage(build.getId(), projectId, userId));
        log.info("Build was queued, buildId={}", build.getId());
        
        return new BuildQueuedResponse(build.getId());
    }
    
    private static ConflictException buildInProgress() {
        return new ConflictException(ErrorCode.BUILD_IN_PROGRESS, "Build already in progress for this project");
    }
    
    public ArtifactResponse getArtifact(UUID userId, String projectId, UUID buildId) {
        PluginBuild build = fetchOrThrow(userId, projectId, buildId);
        if (!build.getStatus().equals(BuildStatus.SUCCESS))
            throw new NotFoundException("Artifact is available only for successful builds");
        if (build.getArtifactKey() == null)
            throw new NotFoundException("The JAR of this old build was removed, build the project again");
        
        GetObjectRequest getObject = GetObjectRequest.builder()
                .bucket(bucket)
                .key(build.getArtifactKey())
                .build();
        
        PresignedGetObjectRequest presigned = presigner.presignGetObject(request -> request
                .signatureDuration(Duration.ofMinutes(linkTtlMinutes))
                .getObjectRequest(getObject));
        
        return new ArtifactResponse(presigned.url().toString(), linkTtlMinutes * 60);
    }
    
    private PluginBuild fetchOrThrow(UUID userId, String projectId, UUID buildId) {
        PluginBuild build = buildRepository.findById(buildId)
                .orElseThrow(() -> new NotFoundException("Build not found"));
        
        if (!build.getProjectId().equals(projectId))
            throw new NotFoundException("Build not found");
        
        if (!build.getOwnerId().equals(userId))
            throw new OwnershipException("Build not found");
        
        return build;
    }
}

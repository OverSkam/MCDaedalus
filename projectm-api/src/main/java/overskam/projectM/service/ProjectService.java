package overskam.projectM.service;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.plummy.visualcore.tools.MapDifferenceExtractor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.common.dto.ProjectDeletedMessage;
import overskam.projectM.config.ProjectLimits;
import overskam.projectM.dto.*;
import overskam.projectM.enums.ErrorCode;
import overskam.projectM.exception.ConflictException;
import overskam.projectM.exception.InvalidRequestException;
import overskam.projectM.exception.NotFoundException;
import overskam.projectM.exception.OwnershipException;
import overskam.projectM.common.model.Project;
import overskam.projectM.repository.mongo.ProjectRepository;
import overskam.projectM.util.SortingUtil;

import java.util.*;
import java.util.function.Consumer;

@Slf4j
@Service
@AllArgsConstructor
public class ProjectService {
    private final ProjectRepository projectRepository;
    private final CleanupTaskPublisher cleanupTaskPublisher;
    private final ProjectDataValidator dataValidator;
    private final ProjectLimits limits;
    
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_SAVE_ATTEMPTS = 5;
    private static final String CONFLICT_MESSAGE = "The project was changed by another save, reload it and try again";
    
    public Page<ProjectNameResponse> getProjectsList(
            UUID userId, int page, int size, String sortBy, String sortDirection) {
        Sort sort = SortingUtil.forProjects(sortBy, sortDirection);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(0, page);
        Page<ProjectNameResponse> projects = projectRepository
                .findProjectNamesByOwnerId(userId, PageRequest.of(safePage, safeSize, sort))
                .map(project -> new ProjectNameResponse(project.getId(), project.getName()));
        log.info("Fetch of projects list for user with id: {} was successful", userId);
        return projects;
    }
    
    public ProjectResponse getProject(UUID userId, String projectId) {
        Project project = fetchOrThrow(userId, projectId);
        log.info("Project with id: {} was fetched successfully", projectId);
        return new ProjectResponse(project.getId(), project.getName(), project.getProjectData(), project.getRevision());
    }
    
    /**
     * The cleanup message is stored first: if that fails, or if Mongo refuses the delete, nothing
     * is lost. The other order could leave builds and artifacts behind with nobody to remove them.
     */
    @Transactional
    public void deleteProject(UUID userId, String projectId) {
        Project project = fetchOrThrow(userId, projectId);
        cleanupTaskPublisher.publishProjectDeleted(new ProjectDeletedMessage(projectId, userId));
        projectRepository.delete(project);
        log.info("Project with id: {} was deleted successfully", projectId);
    }
    
    public ProjectCreatedResponse createProject(UUID userId, String projectName) {
        if (projectRepository.countByOwnerId(userId) >= limits.projectsPerUser())
            throw new InvalidRequestException(
                    ErrorCode.PROJECT_LIMIT_REACHED, "Project limit reached: " + limits.projectsPerUser());
        
        Project project = new Project();
        project.setOwnerId(userId);
        project.setName(projectName);
        
        Map<String, Object> defaultProjectData = new LinkedHashMap<>();
        defaultProjectData.put("type", "plugin");
        defaultProjectData.put("commandModules", Map.of());
        defaultProjectData.put("functionModules", Map.of());
        defaultProjectData.put("eventModules", Map.of());
        project.setProjectData(defaultProjectData);
        
        projectRepository.save(project);
        log.info("Project with id: {} was created successfully", project.getId());
        return new ProjectCreatedResponse(project.getId());
    }
    
    public Long updateProjectMetadata(UUID userId, String projectId, ProjectMetadataRequest projectMetadataRequest) {
        Long revision = modify(userId, projectId, null,
                project -> setIfNotNull(project::setName, projectMetadataRequest.name()));
        log.info("Metadata of project with id: {} was update successfully", projectId);
        return revision;
    }
    
    public Long updateProjectData(
            UUID userId, String projectId, List<SequencedMap<String, Object>> patch, Long expectedRevision) {
        Long revision = modify(userId, projectId, expectedRevision, project ->
                project.setProjectData(applyPatch(project, patch)));
        log.info("Project data of project with id: {} was updated successfully", projectId);
        return revision;
    }
    
    public Long replaceProjectData(
            UUID userId, String projectId, ReplaceProjectDataRequest changeProjectDataRequest, Long expectedRevision) {
        dataValidator.validate(changeProjectDataRequest.projectData());
        Long revision = modify(userId, projectId, expectedRevision, project ->
                project.setProjectData(changeProjectDataRequest.projectData()));
        log.info("Project data of project with id: {} was update successfully", projectId);
        return revision;
    }
    
    /**
     * Loads, changes and saves the project so that no concurrent save is overwritten unnoticed.
     * A client that names the revision it started from gets a conflict if that is no longer the
     * latest one. For a client that does not, the change is applied again to the latest version.
     */
    private Long modify(UUID userId, String projectId, Long expectedRevision, Consumer<Project> change) {
        for (int attempt = 1; ; attempt++) {
            Project project = fetchOrThrow(userId, projectId);
            if (expectedRevision != null && !expectedRevision.equals(project.getRevision()))
                throw new ConflictException(ErrorCode.PROJECT_CHANGED, CONFLICT_MESSAGE);
            
            change.accept(project);
            try {
                projectRepository.save(project);
                return project.getRevision();
            } catch (OptimisticLockingFailureException e) {
                if (expectedRevision != null || attempt == MAX_SAVE_ATTEMPTS)
                    throw new ConflictException(ErrorCode.PROJECT_CHANGED, CONFLICT_MESSAGE);
            }
        }
    }
    
    private SequencedMap<String, Object> applyPatch(Project project, List<SequencedMap<String, Object>> patch) {
        SequencedMap<String, Object> oldData =
                new LinkedHashMap<>(Optional.ofNullable(project.getProjectData()).orElseGet(LinkedHashMap::new));
        SequencedMap<String, Object> newData;
        try {
            newData = MapDifferenceExtractor.restore(oldData, patch);
        } catch (IllegalArgumentException e) {
            log.warn("Invalid patch for project {}: {}", project.getId(), e.getMessage());
            throw new InvalidRequestException("Patch could not be applied: " + e.getMessage());
        }
        dataValidator.validate(newData);
        return newData;
    }
    
    private Project fetchOrThrow(UUID userId, String projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        
        if (!project.getOwnerId().equals(userId))
            throw new OwnershipException("Project not found");
        
        return project;
    }
    
    private <T> void setIfNotNull(Consumer<T> setter, T value) {
        if (value != null)
            setter.accept(value);
    }
}

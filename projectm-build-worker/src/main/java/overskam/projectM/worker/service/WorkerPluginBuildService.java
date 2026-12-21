package overskam.projectM.worker.service;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.worker.repository.jpa.PluginBuildRepository;

import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@AllArgsConstructor
public class WorkerPluginBuildService {
    private final PluginBuildRepository buildRepository;
    
    private static final int MAX_ERROR_LENGTH = 2000;
    
    /**
     * A build that takes the worker down with it is redelivered every time. This stops the loop.
     */
    private static final int MAX_ATTEMPTS = 5;
    
    /**
     * Takes the build for this worker. The returned claim carries the attempt number, and only the
     * latest attempt may finish the build, so a worker that lost its claim cannot overwrite the result.
     *
     * @param redelivered whether the broker gave the message out before. It does that only when the
     *                    previous consumer is gone, so a RUNNING build then belongs to nobody.
     */
    @Transactional
    public Optional<Claim> claim(UUID buildId, boolean redelivered) {
        int claimed = buildRepository.claim(buildId, BuildStatus.QUEUED, BuildStatus.RUNNING, Integer.MAX_VALUE);
        
        if (claimed == 0 && redelivered) {
            claimed = buildRepository.claim(buildId, BuildStatus.RUNNING, BuildStatus.RUNNING, MAX_ATTEMPTS);
            if (claimed == 1)
                log.warn("Took over build {} from a worker that disappeared", buildId);
            else if (buildRepository.failIfCurrent(buildId, BuildStatus.RUNNING, BuildStatus.FAILED,
                    "The build repeatedly crashed the compiler") == 1)
                log.error("Gave up on build {} after {} attempts", buildId, MAX_ATTEMPTS);
        }
        
        return claimed == 0
                ? Optional.empty()
                : buildRepository.findById(buildId).map(build -> new Claim(buildId, build.getAttempt()));
    }
    
    @Transactional
    public void release(Claim claim) {
        buildRepository.release(claim.buildId(), claim.attempt(), BuildStatus.RUNNING, BuildStatus.QUEUED);
    }
    
    @Transactional
    public boolean markSuccess(Claim claim, String artifactKey) {
        return finish(claim, BuildStatus.SUCCESS, artifactKey, null, null);
    }
    
    @Transactional
    public void markFailed(Claim claim, String errorMessage) {
        finish(claim, BuildStatus.FAILED, null, truncate(errorMessage), null);
    }
    
    @Transactional
    public void markInvalid(Claim claim, String reportsJson) {
        finish(claim, BuildStatus.FAILED, null, null, reportsJson);
    }
    
    /**
     * Fails a build that was released back to the queue but will not be tried again.
     */
    @Transactional
    public void giveUp(UUID buildId, String errorMessage) {
        buildRepository.failIfCurrent(buildId, BuildStatus.QUEUED, BuildStatus.FAILED, errorMessage);
    }
    
    private boolean finish(Claim claim, BuildStatus status, String artifactKey, String errorMessage, String errorDetails) {
        boolean finished = buildRepository.finish(claim.buildId(), claim.attempt(), BuildStatus.RUNNING,
                status, artifactKey, errorMessage, errorDetails) == 1;
        if (!finished)
            log.warn("Attempt {} no longer owns build {}, its result {} is discarded",
                    claim.attempt(), claim.buildId(), status);
        return finished;
    }
    
    private static String truncate(String s) {
        if (s == null || s.length() <= MAX_ERROR_LENGTH) return s;
        return s.substring(0, MAX_ERROR_LENGTH - 3) + "...";
    }
    
    public record Claim(UUID buildId, int attempt) {
    }
}

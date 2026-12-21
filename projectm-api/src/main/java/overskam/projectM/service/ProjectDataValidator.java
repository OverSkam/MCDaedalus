package overskam.projectM.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import overskam.projectM.config.ProjectLimits;
import overskam.projectM.exception.InvalidRequestException;
import overskam.projectM.exception.PayloadTooLargeException;
import tools.jackson.databind.ObjectMapper;

import java.util.Collection;
import java.util.Map;

/**
 * Refuses documents that Mongo could not store, before they turn into an internal error.
 */
@Component
@RequiredArgsConstructor
public class ProjectDataValidator {
    // Mongo stops at 100 levels, and the document itself is already one of them
    private static final int MAX_DEPTH = 90;
    
    private final ProjectLimits limits;
    private final ObjectMapper objectMapper;
    
    public void validate(Map<String, Object> projectData) {
        checkStructure(projectData, 1);
        if (objectMapper.writeValueAsBytes(projectData).length > limits.projectSize().toBytes())
            throw new PayloadTooLargeException("Project is too large, the limit is "
                    + limits.projectSize().toKilobytes() + " KB");
    }
    
    private void checkStructure(Object value, int depth) {
        if (depth > MAX_DEPTH)
            throw new InvalidRequestException("Project data is nested too deeply");
        
        if (value instanceof Map<?, ?> map)
            map.forEach((key, child) -> {
                if (key.toString().contains("."))
                    throw new InvalidRequestException("Project data keys must not contain dots: " + key);
                checkStructure(child, depth + 1);
            });
        else if (value instanceof Collection<?> items)
            items.forEach(child -> checkStructure(child, depth + 1));
    }
}

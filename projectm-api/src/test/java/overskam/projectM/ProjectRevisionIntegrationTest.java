package overskam.projectM;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import overskam.projectM.dto.ReplaceProjectDataRequest;
import overskam.projectM.exception.ConflictException;
import overskam.projectM.service.ProjectService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "app.jwt.secret=dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
class ProjectRevisionIntegrationTest extends AbstractIntegrationTest {
    
    @Autowired
    private ProjectService projectService;
    
    private final UUID ownerId = UUID.randomUUID();
    private String projectId;
    
    @BeforeEach
    void createProject() {
        projectId = projectService.createProject(ownerId, "Test").id();
    }
    
    @Test
    @DisplayName("Refuses a save based on an old revision and keeps the newer data")
    void refusesStaleSave() {
        Long revision = projectService.getProject(ownerId, projectId).revision();
        Long next = projectService.replaceProjectData(ownerId, projectId, data("first"), revision);
        
        assertThrowsExactly(ConflictException.class,
                () -> projectService.replaceProjectData(ownerId, projectId, data("second"), revision));
        
        assertEquals(revision + 1, next);
        assertEquals("first", projectService.getProject(ownerId, projectId).projectData().get("value"));
    }
    
    @Test
    @DisplayName("Keeps every concurrent patch of a client that sends no revision")
    void mergesConcurrentPatches() {
        IntStream.range(0, 4).parallel().forEach(i ->
                projectService.updateProjectData(ownerId, projectId, List.of(add("key" + i)), null));
        
        Map<String, Object> data = projectService.getProject(ownerId, projectId).projectData();
        for (int i = 0; i < 4; i++)
            assertTrue(data.containsKey("key" + i), data.toString());
    }
    
    private static ReplaceProjectDataRequest data(String value) {
        return new ReplaceProjectDataRequest(Map.of("value", value));
    }
    
    private static SequencedMap<String, Object> add(String key) {
        SequencedMap<String, Object> step = new LinkedHashMap<>();
        step.put("op", "replace");
        step.put("path", "/" + key);
        step.put("value", 1);
        return step;
    }
}

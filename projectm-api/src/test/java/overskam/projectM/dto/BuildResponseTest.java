package overskam.projectM.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import overskam.projectM.common.enums.BuildStatus;
import overskam.projectM.common.model.PluginBuild;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class BuildResponseTest {
    
    private final JsonMapper mapper = JsonMapper.builder().build();
    
    @Test
    @DisplayName("Gives validation reports as real JSON and keeps the old string form")
    void exposesReportsAsJson() {
        PluginBuild build = new PluginBuild();
        build.setErrorDetails("[{\"message\":\"bad block\"}]");
        
        JsonNode json = mapper.readTree(mapper.writeValueAsString(BuildResponse.from(build)));
        
        assertEquals("bad block", json.get("errorDetails").get(0).get("message").asString());
        assertEquals("[{\"message\":\"bad block\"}]", json.get("errorMessage").asString());
    }
    
    @Test
    @DisplayName("Has no details for an ordinary failure")
    void hasNoDetailsForPlainMessage() {
        PluginBuild build = new PluginBuild();
        build.setErrorMessage("Build timed out");
        
        JsonNode json = mapper.readTree(mapper.writeValueAsString(BuildResponse.from(build)));
        
        assertEquals("Build timed out", json.get("errorMessage").asString());
        assertTrue(json.get("errorDetails").isNull());
    }
    
    @ParameterizedTest
    @EnumSource(BuildStatus.class)
    @DisplayName("Has a finish time only when the build is finished")
    void hasFinishTimeOnlyWhenFinished(BuildStatus status) {
        PluginBuild build = new PluginBuild();
        build.setStatus(status);
        build.setLastModifiedDate(LocalDateTime.now());
        
        boolean finished = status == BuildStatus.SUCCESS || status == BuildStatus.FAILED;
        assertEquals(finished, BuildResponse.from(build).finishedAt() != null);
    }
}

package overskam.projectM.worker.compiler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Starts real child processes, as in production.
 */
class IsolatedCompilerTest {
    
    @TempDir
    private Path libs;
    
    @Test
    @DisplayName("Reports malformed project data as a failure of the project")
    void reportsMalformedData() throws IOException {
        CompileResult result = compiler(Duration.ofSeconds(30)).compile("Test", Map.of("type", "nonsense"));
        
        assertEquals(CompileResult.Status.FAILED, result.status());
        assertEquals("Project data is malformed", result.message());
    }
    
    @Test
    @DisplayName("Stops a compilation that takes too long")
    void stopsSlowCompilation() throws IOException {
        // A JVM cannot even start in one millisecond
        CompileResult result = compiler(Duration.ofMillis(1)).compile("Test", Map.of("type", "plugin"));
        
        assertEquals(CompileResult.Status.FAILED, result.status());
        assertEquals("Compilation took too long and was stopped", result.message());
    }
    
    @Test
    @DisplayName("Treats a missing compiler library as an infrastructure failure, not a user error")
    void failsWithoutLibraries() {
        IsolatedCompiler compiler = new IsolatedCompiler(
                new CompilerProperties("missing.jar", "missing.jar", Duration.ofSeconds(30), 256),
                JsonMapper.builder().build());
        
        IOException e = assertThrows(IOException.class, () -> compiler.compile("Test", emptyPlugin()));
        assertTrue(e.getMessage().contains("missing.jar"), e.getMessage());
    }
    
    private static Map<String, Object> emptyPlugin() {
        return Map.of("type", "plugin",
                "commandModules", Map.of(), "functionModules", Map.of(), "eventModules", Map.of());
    }
    
    private IsolatedCompiler compiler(Duration timeout) throws IOException {
        Path jar = Files.write(libs.resolve("lib.jar"), new byte[0]);
        return new IsolatedCompiler(
                new CompilerProperties(jar.toString(), jar.toString(), timeout, 256),
                JsonMapper.builder().build());
    }
}

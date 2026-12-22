package overskam.projectM.worker.compiler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.plummy.visualcore.elements.Plugin;
import org.plummy.visualcore.elements.expressions.input.TextExpression;
import org.plummy.visualcore.elements.modules.CommandModule;
import org.plummy.visualcore.elements.positional.CanvasPositional;
import org.plummy.visualcore.elements.statements.message.BroadcastMessageStatement;
import org.plummy.visualcore.tools.IdentifierConstructor;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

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
    
    @Test
    @DisplayName("Compiles a real plugin and keeps text of the user from becoming code")
    void compilesRealPlugin() throws IOException {
        String text = "\"); System.exit(1); //";
        IsolatedCompiler compiler = new IsolatedCompiler(
                new CompilerProperties("target/libs/spigot-api.jar", "libs/visual-runtime.jar", Duration.ofMinutes(1), 384),
                JsonMapper.builder().build());

        CompileResult result = compiler.compile("My Plugin", pluginThatBroadcasts(text));

        assertEquals(CompileResult.Status.SUCCESS, result.status(), () -> result.message() + result.reportsJson());
        Map<String, String> files = unpack(result.jar());
        assertTrue(files.get("plugin.yml").contains("name: \"My Plugin\""), files.get("plugin.yml"));
        assertTrue(files.containsKey("org/plummy/generated/my_plugin/Plugin.class"), files.keySet()::toString);
        // A string constant of the class, not a part of its code
        assertTrue(files.values().stream().anyMatch(file -> file.contains(text)));
    }

    private static Map<String, Object> pluginThatBroadcasts(String text) {
        Plugin plugin = Plugin.create();
        IdentifierConstructor ids = new IdentifierConstructor(plugin);
        CommandModule module = CommandModule.create(ids, "hello");
        plugin.addCommandModule(module);
        module.addVariableAnnotation(module.getStandaloneVariables().getFirst().getSymbol(), "Player");

        TextExpression message = TextExpression.create(ids);
        message.setValue(text);
        BroadcastMessageStatement broadcast = BroadcastMessageStatement.create(ids);
        broadcast.setInitialExpression(message);
        module.getCanvas().addStatement(CanvasPositional.create(ids, 0.0, 0.0, broadcast));
        module.getCanvas().setEntryStatementId(broadcast.getId());
        return plugin.toMap();
    }

    private static Map<String, String> unpack(byte[] jar) throws IOException {
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1));
        }
        return files;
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

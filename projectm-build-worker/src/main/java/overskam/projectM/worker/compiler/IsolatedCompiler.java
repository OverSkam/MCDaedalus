package overskam.projectM.worker.compiler;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Compiles a project in a separate JVM. User input then never meets the credentials of the worker:
 * the child starts with an empty environment. A compile that hangs or eats memory takes down only
 * itself.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IsolatedCompiler {
    private static final String BOOT_LAUNCHER = "org.springframework.boot.loader.launch.PropertiesLauncher";
    private static final int OUT_OF_MEMORY_EXIT_CODE = 3;
    private static final int LOG_TAIL = 4000;
    private static final int DELETE_ATTEMPTS = 10;
    private static final long DELETE_PAUSE_MS = 100;
    
    private final CompilerProperties properties;
    private final ObjectMapper objectMapper;
    
    /**
     * An empty environment for the child is not enough on Linux: a process may read the environment of
     * any other process of the same user, unless that one is protected as in the Dockerfile.
     */
    @PostConstruct
    void warnWhenCredentialsAreExposed() {
        if (Files.isReadable(Path.of("/proc/self/environ")))
            log.warn("The compiler process can read the credentials of this worker. Run it from its Docker image");
    }
    
    public CompileResult compile(String projectName, Map<String, Object> projectData) throws IOException {
        Path workDir = Files.createTempDirectory("compile-");
        try {
            objectMapper.writeValue(workDir.resolve(CompileRequest.FILE).toFile(), new CompileRequest(
                    projectName, projectData,
                    absolute(properties.spigotApiPath()), absolute(properties.visualRuntimePath())));
            return run(workDir);
        } finally {
            deleteQuietly(workDir);
        }
    }

    /**
     * Windows keeps the files of a killed process locked for a moment. A leftover temporary directory
     * must not hide the result of the compilation.
     */
    private static void deleteQuietly(Path directory) {
        IOException failure = null;
        for (int attempt = 0; attempt < DELETE_ATTEMPTS; attempt++) {
            try {
                FileSystemUtils.deleteRecursively(directory);
                return;
            } catch (IOException e) {
                failure = e;
            }
            try {
                Thread.sleep(DELETE_PAUSE_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        log.warn("Could not delete {}", directory, failure);
    }

    private CompileResult run(Path workDir) throws IOException {
        Path output = workDir.resolve("output.log");
        ProcessBuilder builder = new ProcessBuilder(command(workDir))
                .directory(workDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile());
        clearEnvironment(builder.environment());
        
        Process process = builder.start();
        try {
            if (!process.waitFor(properties.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("Compilation was stopped after {}", properties.timeout());
                return CompileResult.failed("Compilation took too long and was stopped");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while compiling", e);
        } finally {
            stop(process);
        }
        
        if (process.exitValue() == OUT_OF_MEMORY_EXIT_CODE)
            return CompileResult.failed("Compilation needed too much memory and was stopped");
        if (process.exitValue() != 0)
            throw new IOException("Compiler process failed with exit code " + process.exitValue() + ": " + tail(output));
        
        CompileResult result = objectMapper.readValue(
                workDir.resolve(CompilerMain.RESULT_FILE).toFile(), CompileResult.class);
        if (result.status() != CompileResult.Status.SUCCESS)
            log.info("Project was not compiled: {}", tail(output));
        return result;
    }
    
    private List<String> command(Path workDir) {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classPath = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
                .map(IsolatedCompiler::absolute)
                .collect(Collectors.joining(File.pathSeparator));
        // In the packaged application the classes sit inside nested jars, which only the Boot launcher can read
        boolean packaged = getClass().getClassLoader().getResource(BOOT_LAUNCHER.replace('.', '/') + ".class") != null;
        
        return List.of(
                java,
                "-Xmx" + properties.maxHeapMb() + "m",
                "-XX:+UseSerialGC",
                "-XX:TieredStopAtLevel=1",
                "-XX:+ExitOnOutOfMemoryError",
                "-Djava.io.tmpdir=" + workDir,
                "-Dloader.main=" + CompilerMain.class.getName(),
                "-cp", classPath,
                packaged ? BOOT_LAUNCHER : CompilerMain.class.getName(),
                workDir.toString());
    }
    
    private static void clearEnvironment(Map<String, String> environment) {
        String systemRoot = environment.get("SystemRoot");
        environment.clear();
        // Windows cannot open sockets or load some libraries without it
        if (systemRoot != null)
            environment.put("SystemRoot", systemRoot);
    }
    
    private static void stop(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        try {
            // Its files cannot be deleted on Windows while it is still alive
            process.waitFor(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    private static String absolute(String path) {
        return Path.of(path).toAbsolutePath().toString();
    }
    
    private static String tail(Path file) throws IOException {
        String text = new String(Files.readAllBytes(file));
        return text.length() <= LOG_TAIL ? text : text.substring(text.length() - LOG_TAIL);
    }
}

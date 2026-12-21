package overskam.projectM.worker.compiler;

import org.plummy.visualcore.elements.Plugin;
import org.plummy.visualcore.exceptions.compilation.InvalidSourcesException;
import org.plummy.visualcore.exceptions.validation.data.DataValidationException;
import org.plummy.visualcore.reports.Report;
import org.plummy.visualcore.tools.PluginCompiler;
import org.plummy.visualcore.tools.PluginValidator;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Entry point of the child process started by {@link IsolatedCompiler}. It knows nothing but the
 * files in its working directory. An exception here means a non-zero exit code, which the parent
 * treats as an infrastructure failure.
 */
public final class CompilerMain {
    static final String RESULT_FILE = "result.json";
    
    private CompilerMain() {
    }
    
    public static void main(String[] args) throws IOException {
        Path workDir = Path.of(args[0]);
        JsonMapper mapper = JsonMapper.builder().build();
        
        CompileRequest request = mapper.readValue(workDir.resolve(CompileRequest.FILE).toFile(), CompileRequest.class);
        mapper.writeValue(workDir.resolve(RESULT_FILE).toFile(), compile(request, mapper));
        // A thread left behind by the compiler must not keep the process alive
        System.exit(0);
    }
    
    private static CompileResult compile(CompileRequest request, JsonMapper mapper) throws IOException {
        Plugin plugin;
        try {
            plugin = Plugin.fromMap(request.projectData());
        } catch (RuntimeException e) {
            e.printStackTrace();
            return CompileResult.failed("Project data is malformed");
        }
        
        PluginValidator validator = new PluginValidator();
        var reports = validator.collectPluginPreCompileReports(plugin);
        if (!reports.isEmpty())
            return CompileResult.invalid(mapper.writeValueAsString(reports.stream().map(Report::toMap).toList()));
        
        // The compiler would only fail with a confusing message about the generated sources
        requireFile(request.spigotApiPath());
        requireFile(request.visualRuntimePath());
        
        PluginCompiler compiler = new PluginCompiler(request.spigotApiPath(), request.visualRuntimePath(), validator);
        try {
            return CompileResult.success(compiler.compilePlugin(plugin, request.projectName(), "1.0.0", "ProjectM"));
        } catch (DataValidationException | InvalidSourcesException | IllegalArgumentException e) {
            e.printStackTrace();
            return CompileResult.failed(e.getMessage());
        }
    }
    
    private static void requireFile(String path) throws IOException {
        if (!Files.isReadable(Path.of(path)))
            throw new IOException("Compiler library is missing: " + path);
    }
}

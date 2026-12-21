package overskam.projectM.worker.compiler;

import java.util.Map;

record CompileRequest(
        String projectName,
        Map<String, Object> projectData,
        String spigotApiPath,
        String visualRuntimePath
) {
    static final String FILE = "request.json";
}

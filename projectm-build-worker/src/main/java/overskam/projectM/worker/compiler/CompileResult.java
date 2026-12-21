package overskam.projectM.worker.compiler;

/**
 * What came out of a compilation that ran to an answer. Infrastructure failures are exceptions instead.
 *
 * @param jar         the plugin, only when status is SUCCESS
 * @param message     why the project cannot be compiled, only when status is FAILED
 * @param reportsJson validation reports as a JSON array, only when status is INVALID
 */
public record CompileResult(Status status, byte[] jar, String message, String reportsJson) {
    public enum Status { SUCCESS, FAILED, INVALID }
    
    static CompileResult success(byte[] jar) {
        return new CompileResult(Status.SUCCESS, jar, null, null);
    }
    
    static CompileResult failed(String message) {
        return new CompileResult(Status.FAILED, null, message, null);
    }
    
    static CompileResult invalid(String reportsJson) {
        return new CompileResult(Status.INVALID, null, null, reportsJson);
    }
}

package overskam.projectM.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import overskam.projectM.enums.ErrorCode;

/**
 * @param code only in failures
 */
public record ApiResponse<T>(
        String message,
        T data,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        ErrorCode code
) {
    public ApiResponse(String message, T data) {
        this(message, data, null);
    }
    
    public static <T> ApiResponse<T> of(String message, T data) {
        return new ApiResponse<>(message, data);
    }
    
    public static <T> ApiResponse<T> error(ErrorCode code, String message) {
        return new ApiResponse<>(message, null, code);
    }
}

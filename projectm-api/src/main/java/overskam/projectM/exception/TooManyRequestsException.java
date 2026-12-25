package overskam.projectM.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

@Getter
public class TooManyRequestsException extends ApiException {
    private final long retryAfterSeconds;
    
    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.RATE_LIMITED, message);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}

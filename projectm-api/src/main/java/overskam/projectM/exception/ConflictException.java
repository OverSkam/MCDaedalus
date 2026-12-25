package overskam.projectM.exception;

import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

public class ConflictException extends ApiException {
    public ConflictException(ErrorCode code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}

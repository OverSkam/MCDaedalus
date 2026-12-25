package overskam.projectM.exception;

import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

public class InvalidRequestException extends ApiException {
    public InvalidRequestException(String message) {
        this(ErrorCode.INVALID_REQUEST, message);
    }
    
    public InvalidRequestException(ErrorCode code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }
}

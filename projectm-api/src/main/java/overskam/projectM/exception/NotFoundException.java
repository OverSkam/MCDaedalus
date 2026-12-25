package overskam.projectM.exception;

import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

public class NotFoundException extends ApiException{
    public NotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, message);
    }
}

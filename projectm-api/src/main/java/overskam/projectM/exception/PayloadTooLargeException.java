package overskam.projectM.exception;

import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

public class PayloadTooLargeException extends ApiException {
    public PayloadTooLargeException(String message) {
        super(HttpStatus.CONTENT_TOO_LARGE, ErrorCode.TOO_LARGE, message);
    }
}

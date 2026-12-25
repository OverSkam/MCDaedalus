package overskam.projectM.exception;

import org.springframework.http.HttpStatus;
import overskam.projectM.enums.ErrorCode;

/**
 * The resource belongs to someone else. Answered as 404, the same as a missing one, so that ids
 * of other users cannot be probed.
 */
public class OwnershipException extends ApiException {
    public OwnershipException(String message) {
        super(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, message);
    }
}

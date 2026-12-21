package overskam.projectM.exception;

import org.springframework.http.HttpStatus;

/**
 * The resource belongs to someone else. Answered as 404, the same as a missing one, so that ids
 * of other users cannot be probed.
 */
public class OwnershipException extends ApiException {
    public OwnershipException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }
}

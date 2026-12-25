package overskam.projectM.enums;

/**
 * What went wrong, for programs. The message next to it is for people and may be reworded at any
 * time; a code never changes its meaning.
 */
public enum ErrorCode {
    INVALID_REQUEST,
    VALIDATION_FAILED,
    AUTHENTICATION_REQUIRED,
    SESSION_EXPIRED,
    INVALID_CREDENTIALS,
    EMAIL_NOT_VERIFIED,
    NOT_FOUND,
    CONFLICT,
    PROJECT_CHANGED,
    PROJECT_LIMIT_REACHED,
    BUILD_IN_PROGRESS,
    TOO_LARGE,
    RATE_LIMITED,
    INTERNAL_ERROR
}

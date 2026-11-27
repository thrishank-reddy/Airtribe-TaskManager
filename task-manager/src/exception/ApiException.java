package exception;

import java.util.List;

/** Base class for every error the API reports: HTTP-like status + string error code. */
public class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final List<FieldIssue> details;

    public ApiException(int status, String code, String message, List<FieldIssue> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details == null ? List.of() : List.copyOf(details);
    }
    public ApiException(int status, String code, String message) {
        this(status, code, message, null);
    }
    public int getStatus() { return status; }
    public String getCode() { return code; }
    public List<FieldIssue> getDetails() { return details; }
}

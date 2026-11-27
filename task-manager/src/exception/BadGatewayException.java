package exception;

import java.util.List;

public class BadGatewayException extends ApiException {
    public BadGatewayException(String message, List<FieldIssue> details) {
        super(502, "BAD_GATEWAY", message, details);
    }
    public BadGatewayException(String message) { this(message, null); }
}

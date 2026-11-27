package exception;

import java.util.List;

public class ValidationException extends ApiException {
    public ValidationException(List<FieldIssue> issues) {
        super(400, "VALIDATION_ERROR", "Validation failed", issues);
    }
    public ValidationException(String field, String issue) {
        this(List.of(new FieldIssue(field, issue)));
    }
}

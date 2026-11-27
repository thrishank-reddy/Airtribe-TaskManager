package api;

import exception.ApiException;
import exception.FieldIssue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The ONE place where the error shape is built. code and message are always Strings. */
public final class ErrorResponseFactory {
    private ErrorResponseFactory() { }

    public static ApiResponse from(ApiException e) {
        List<Object> details = new ArrayList<>();
        for (FieldIssue f : e.getDetails()) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("field", f.getField());
            d.put("issue", f.getIssue());
            details.add(d);
        }
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", e.getCode());
        error.put("message", e.getMessage() == null ? "" : e.getMessage());
        error.put("details", details);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error);
        return new ApiResponse(e.getStatus(), body);
    }

    /** Any non-ApiException becomes a 500 in the same shape (internal text is not leaked). */
    public static ApiResponse internal(Exception e) {
        return from(new ApiException(500, "INTERNAL_ERROR", "Unexpected server error"));
    }
}

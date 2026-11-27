package api;

import parser.SimpleJson;

public class ApiResponse {
    private final int status;
    private final Object body;   // Map / List / String / null

    public ApiResponse(int status, Object body) {
        this.status = status;
        this.body = body;
    }
    public int getStatus() { return status; }
    public Object getBody() { return body; }
    public String toJson() { return SimpleJson.toJson(body); }
    @Override public String toString() { return "HTTP " + status + " " + toJson(); }
}

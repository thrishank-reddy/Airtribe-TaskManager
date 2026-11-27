package parser;

import exception.ApiException;
import exception.BadGatewayException;
import exception.ServiceUnavailableException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stand-in for the instructor's LlmClient (Anthropic Messages API). Key comes from LLM_API_KEY only. */
public class HttpLlmClient implements LlmClient {
    private static final String MODEL = "claude-sonnet-4-6";

    @Override
    public String complete(String prompt) {
        String key = System.getenv("LLM_API_KEY");
        if (key == null || key.isBlank()) {
            throw new ServiceUnavailableException("LLM_API_KEY is not set; AI features are unavailable");
        }
        try {
            Map<String, Object> msg = new LinkedHashMap<>();
            msg.put("role", "user");
            msg.put("content", prompt);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", MODEL);
            body.put("max_tokens", 1000);
            body.put("messages", List.of(msg));

            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                    .timeout(Duration.ofSeconds(20))
                    .header("content-type", "application/json")
                    .header("x-api-key", key)
                    .header("anthropic-version", "2023-06-01")
                    .POST(HttpRequest.BodyPublishers.ofString(SimpleJson.toJson(body)))
                    .build();
            HttpResponse<String> res = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                throw new BadGatewayException("LLM provider answered HTTP " + res.statusCode());
            }
            Map<?, ?> json = (Map<?, ?>) SimpleJson.parse(res.body());
            Map<?, ?> first = (Map<?, ?>) ((List<?>) json.get("content")).get(0);
            return (String) first.get("text");
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new BadGatewayException("LLM call failed: " + e.getMessage());
        }
    }
}

package parser;

import exception.ApiException;
import exception.BadGatewayException;

/** One place that turns every model failure (exception, timeout, empty reply) into a 502. */
final class LlmCalls {
    private LlmCalls() { }

    static String call(LlmClient client, String prompt) {
        String reply;
        try {
            reply = client.complete(prompt);
        } catch (ApiException e) {
            throw e;                                   // e.g. 503 when the key is missing
        } catch (RuntimeException e) {
            throw new BadGatewayException("LLM call failed: " + e.getMessage());
        }
        if (reply == null || reply.trim().isEmpty()) throw new BadGatewayException("LLM returned an empty reply");
        return reply;
    }
}

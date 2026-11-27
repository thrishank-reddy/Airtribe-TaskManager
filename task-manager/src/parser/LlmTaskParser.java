package parser;

import exception.BadGatewayException;
import java.util.Map;

public class LlmTaskParser implements TaskParser {
    private final LlmClient client;

    public LlmTaskParser(LlmClient client) { this.client = client; }

    @Override
    public ParsedTask parse(String text, String today) {
        String reply = LlmCalls.call(client, buildPrompt(text, today));
        Map<?, ?> json = readObject(reply);
        return new ParsedTask(str(json, "title"), str(json, "description"),
                str(json, "dueDate"), str(json, "recurrence"));
    }

    static String buildPrompt(String text, String today) {
        return "You convert one casual to-do sentence into one task.\n"
             + "Today's date is " + today + " (format YYYY-MM-DD). Use it to resolve words like "
             + "\"tomorrow\" or \"next Friday\".\n"
             + "Reply with ONLY a JSON object. No markdown, no commentary. Use exactly these keys:\n"
             + "  \"title\": short imperative string,\n"
             + "  \"description\": one-sentence string,\n"
             + "  \"dueDate\": \"YYYY-MM-DD\" or null,\n"
             + "  \"recurrence\": \"daily\", \"weekly\", \"monthly\" or null.\n"
             + "If the sentence gives no date, use null. Never invent details.\n"
             + "Sentence: " + text;
    }

    private static Map<?, ?> readObject(String reply) {
        String s = reply.trim();
        if (s.startsWith("```")) {                       // tolerate a ```json fence
            int nl = s.indexOf('\n');
            s = nl < 0 ? "" : s.substring(nl + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        Object parsed;
        try {
            parsed = SimpleJson.parse(s.trim());
        } catch (IllegalArgumentException e) {
            throw new BadGatewayException("Model reply is not valid JSON");
        }
        if (!(parsed instanceof Map)) throw new BadGatewayException("Model reply is not a JSON object");
        return (Map<?, ?>) parsed;
    }

    private static String str(Map<?, ?> json, String key) {
        Object v = json.get(key);
        if (v == null) return null;
        if (!(v instanceof String)) throw new BadGatewayException("Model field \"" + key + "\" must be a string");
        return (String) v;
    }
}

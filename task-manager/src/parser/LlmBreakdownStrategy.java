package parser;

import exception.BadGatewayException;
import model.Task;
import model.TaskRequest;
import java.util.ArrayList;
import java.util.List;

public class LlmBreakdownStrategy implements BreakdownStrategy {
    private final LlmClient client;

    public LlmBreakdownStrategy(LlmClient client) { this.client = client; }

    @Override
    public List<TaskRequest> breakDown(Task task) {
        String reply = LlmCalls.call(client, buildPrompt(task));
        List<TaskRequest> out = new ArrayList<>();
        for (String raw : reply.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("- ")) line = line.substring(2);
            if (line.isEmpty()) continue;
            int bar = line.indexOf('|');
            if (bar < 0) throw new BadGatewayException("Model line is not in title|description format: " + line);
            out.add(new TaskRequest(line.substring(0, bar).trim(), line.substring(bar + 1).trim(),
                    "false", null, null));
        }
        if (out.isEmpty()) throw new BadGatewayException("Model returned no subtasks");
        return out;
    }

    static String buildPrompt(Task task) {
        return "Break the following task into 2 to 6 concrete subtasks.\n"
             + "Reply with ONLY the subtasks, one per line, in exactly this format:\n"
             + "title|description\n"
             + "No numbering, no bullets, no blank lines, no other text. Do not use the | character inside a title.\n"
             + "Task title: " + task.getTitle() + "\n"
             + "Task description: " + task.getDescription();
    }
}

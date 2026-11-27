package parser;

import exception.ValidationException;
import model.Task;
import model.TaskRequest;
import java.util.ArrayList;
import java.util.List;

/** Offline breakdown: splits the title on commas and the word "and". */
public class RuleBasedBreakdownStrategy implements BreakdownStrategy {
    @Override
    public List<TaskRequest> breakDown(Task task) {
        List<TaskRequest> out = new ArrayList<>();
        for (String part : task.getTitle().split("\\s*,\\s*|\\s+and\\s+")) {
            String p = part.trim();
            if (!p.isEmpty()) out.add(new TaskRequest(p, "Part of: " + task.getTitle(), "false", null, null));
        }
        if (out.size() < 2) throw new ValidationException("title", "cannot be split into subtasks");
        return out;
    }
}

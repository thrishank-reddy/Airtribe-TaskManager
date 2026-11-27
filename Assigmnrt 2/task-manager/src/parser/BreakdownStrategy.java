package parser;

import model.Task;
import model.TaskRequest;
import java.util.List;

/** Strategy: proposes subtasks for a task. Output is untrusted until the service validates it. */
public interface BreakdownStrategy {
    List<TaskRequest> breakDown(Task task);
}

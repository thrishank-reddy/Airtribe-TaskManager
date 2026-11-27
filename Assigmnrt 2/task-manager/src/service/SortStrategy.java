package service;

import model.Task;
import java.util.List;

public interface SortStrategy {
    /** Returns a new, sorted list; the input is not modified. */
    List<Task> sort(List<Task> tasks);
}

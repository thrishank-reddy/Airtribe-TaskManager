package service;

import model.Task;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Sorts by due date; tasks without a due date always go last. */
public class DueDateSort implements SortStrategy {
    private final boolean descending;
    public DueDateSort(boolean descending) { this.descending = descending; }
    @Override public List<Task> sort(List<Task> tasks) {
        List<Task> out = new ArrayList<>(tasks);
        Comparator<String> dates = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        out.sort(Comparator.comparing(Task::getDueDate, Comparator.nullsLast(dates)));
        return out;
    }
}

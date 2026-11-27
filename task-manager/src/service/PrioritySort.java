package service;

import model.Priority;
import model.Task;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Ascending = LOW, MEDIUM, HIGH. Tasks without a priority always go last. */
public class PrioritySort implements SortStrategy {
    private final boolean descending;
    public PrioritySort(boolean descending) { this.descending = descending; }
    @Override public List<Task> sort(List<Task> tasks) {
        List<Task> out = new ArrayList<>(tasks);
        Comparator<Priority> order = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        out.sort(Comparator.comparing(Task::getPriority, Comparator.nullsLast(order)));
        return out;
    }
}

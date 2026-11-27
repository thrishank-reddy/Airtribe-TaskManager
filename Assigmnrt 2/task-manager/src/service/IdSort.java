package service;

import model.Task;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class IdSort implements SortStrategy {
    private final boolean descending;
    public IdSort(boolean descending) { this.descending = descending; }
    @Override public List<Task> sort(List<Task> tasks) {
        List<Task> out = new ArrayList<>(tasks);
        Comparator<Task> c = Comparator.comparingInt(Task::getId);
        out.sort(descending ? c.reversed() : c);
        return out;
    }
}

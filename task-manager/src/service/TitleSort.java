package service;

import model.Task;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class TitleSort implements SortStrategy {
    private final boolean descending;
    public TitleSort(boolean descending) { this.descending = descending; }
    @Override public List<Task> sort(List<Task> tasks) {
        List<Task> out = new ArrayList<>(tasks);
        Comparator<Task> c = Comparator.comparing(t -> t.getTitle().toLowerCase());
        out.sort(descending ? c.reversed() : c);
        return out;
    }
}

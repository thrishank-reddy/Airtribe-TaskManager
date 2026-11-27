package service;

import model.Task;

/** Matches tasks with a due date on or before the limit. YYYY-MM-DD compares correctly as text. */
public class DueBeforeFilter implements TaskFilter {
    private final String limit;
    public DueBeforeFilter(String limit) { this.limit = limit; }
    @Override public boolean matches(Task t) {
        return t.getDueDate() != null && limit != null && t.getDueDate().compareTo(limit) <= 0;
    }
}

package service;

import exception.FieldIssue;
import model.Priority;
import model.Task;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable query object. Every field is optional, so it is created with a Builder. */
public final class TaskQuery {
    private final List<TaskFilter> filters;
    private final SortStrategy sort;
    private final int page;
    private final int pageSize;
    private final List<FieldIssue> issues;

    private TaskQuery(Builder b) {
        this.filters = Collections.unmodifiableList(new ArrayList<>(b.filters));
        this.sort = b.sort;
        this.page = b.page;
        this.pageSize = b.pageSize;
        this.issues = Collections.unmodifiableList(new ArrayList<>(b.issues));
    }

    public boolean matches(Task t) {
        for (TaskFilter f : filters) if (!f.matches(t)) return false;
        return true;
    }
    public SortStrategy getSort() { return sort; }
    public int getPage() { return page; }
    public int getPageSize() { return pageSize; }
    /** Problems found while building (bad page, bad date...); the service turns them into a 400. */
    public List<FieldIssue> getIssues() { return issues; }

    public static final class Builder {
        private final List<TaskFilter> filters = new ArrayList<>();
        private final List<FieldIssue> issues = new ArrayList<>();
        private SortStrategy sort = new IdSort(false);
        private int page = 1;
        private int pageSize = 10;

        /** Open/Closed: any new TaskFilter class can be plugged in here without editing anything. */
        public Builder filter(TaskFilter f) { filters.add(f); return this; }
        public Builder status(boolean completed) { return filter(new StatusFilter(completed)); }
        public Builder priority(Priority p) { return filter(new PriorityFilter(p)); }
        public Builder keyword(String k) { return filter(new KeywordFilter(k)); }
        public Builder dueBefore(String date) {
            if (!DateUtil.isValid(date)) {
                issues.add(new FieldIssue("dueBefore", "must be a real date in YYYY-MM-DD format"));
            }
            return filter(new DueBeforeFilter(date));
        }
        public Builder sortBy(SortStrategy s) { this.sort = s == null ? new IdSort(false) : s; return this; }
        public Builder page(int p) {
            if (p < 1) issues.add(new FieldIssue("page", "must be 1 or greater"));
            this.page = p;
            return this;
        }
        public Builder pageSize(int s) {
            if (s < 1 || s > 100) issues.add(new FieldIssue("pageSize", "must be between 1 and 100"));
            this.pageSize = s;
            return this;
        }
        public TaskQuery build() { return new TaskQuery(this); }
    }
}

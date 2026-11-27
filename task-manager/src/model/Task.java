package model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable task. Created only through Task.Builder. */
public final class Task {
    private final int id;
    private final String title;
    private final String description;
    private final boolean completed;
    private final String dueDate;      // YYYY-MM-DD or null
    private final Priority priority;   // or null
    private final Integer parentId;    // null for top-level tasks
    private final String recurrence;   // e.g. "monthly" or null

    private Task(Builder b) {
        this.id = b.id;
        this.title = b.title;
        this.description = b.description;
        this.completed = b.completed;
        this.dueDate = b.dueDate;
        this.priority = b.priority;
        this.parentId = b.parentId;
        this.recurrence = b.recurrence;
    }

    public int getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public boolean isCompleted() { return completed; }
    public String getDueDate() { return dueDate; }
    public Priority getPriority() { return priority; }
    public Integer getParentId() { return parentId; }
    public String getRecurrence() { return recurrence; }
    public boolean isSubtask() { return parentId != null; }

    /** Starts a new builder pre-filled with this task's values (used for "modified copies"). */
    public Builder toBuilder() {
        return new Builder(title, description, completed)
                .id(id).dueDate(dueDate).priority(priority).parentId(parentId).recurrence(recurrence);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("description", description);
        m.put("completed", completed);
        m.put("dueDate", dueDate);
        m.put("priority", priority == null ? null : priority.name());
        m.put("parentId", parentId);
        m.put("recurrence", recurrence);
        return m;
    }

    public static final class Builder {
        private final String title;          // required
        private final String description;    // required
        private boolean completed;           // required
        private int id;                      // 0 = not saved yet
        private String dueDate;
        private Priority priority;
        private Integer parentId;
        private String recurrence;

        public Builder(String title, String description, boolean completed) {
            this.title = title;
            this.description = description;
            this.completed = completed;
        }
        public Builder id(int id) { this.id = id; return this; }
        public Builder completed(boolean c) { this.completed = c; return this; }
        public Builder dueDate(String d) { this.dueDate = d; return this; }
        public Builder priority(Priority p) { this.priority = p; return this; }
        public Builder parentId(Integer p) { this.parentId = p; return this; }
        public Builder recurrence(String r) { this.recurrence = r; return this; }
        public Task build() { return new Task(this); }
    }
}

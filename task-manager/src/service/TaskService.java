package service;

import event.TaskEventListener;
import exception.FieldIssue;
import exception.NotFoundException;
import exception.ValidationException;
import model.Page;
import model.Priority;
import model.Task;
import model.TaskRequest;
import repository.TaskRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Business logic + validation. Depends on the TaskRepository interface (Dependency Inversion). Subject of the Observer pattern. */
public class TaskService {
    private final TaskRepository repo;
    private final List<TaskEventListener> listeners = new CopyOnWriteArrayList<>();

    public TaskService(TaskRepository repo) { this.repo = repo; }

    // ---------- Observer ----------
    public void addListener(TaskEventListener l) { listeners.add(l); }
    public void removeListener(TaskEventListener l) { listeners.remove(l); }
    private void announce(String type, Task t) {
        for (TaskEventListener l : listeners) l.onEvent(type, t);
    }

    // ---------- CRUD ----------
    public Task create(TaskRequest r) {
        Task saved = repo.save(validated(r).build());
        announce("CREATED", saved);
        return saved;
    }

    public Task get(int id) {
        return repo.findById(id).orElseThrow(() -> new NotFoundException("Task " + id + " not found"));
    }

    public Task update(int id, TaskRequest r) {
        Task old = get(id);
        Task saved = repo.save(validated(r).id(old.getId()).parentId(old.getParentId()).build());
        announce("UPDATED", saved);
        if (!old.isCompleted() && saved.isCompleted()) announce("COMPLETED", saved);
        return saved;
    }

    public Task complete(int id) {
        Task old = get(id);
        if (old.isCompleted()) return old;
        Task saved = repo.save(old.toBuilder().completed(true).build());
        announce("COMPLETED", saved);
        return saved;
    }

    /** Deleting a parent also deletes its subtasks. */
    public void delete(int id) {
        Task parent = get(id);
        for (Task child : listSubtasks(id)) {
            repo.delete(child.getId());
            announce("DELETED", child);
        }
        repo.delete(id);
        announce("DELETED", parent);
    }

    // ---------- Subtasks ----------
    public Task createSubtask(int parentId, TaskRequest r) {
        Task parent = get(parentId);
        requireTopLevel(parent, "cannot be given subtasks");
        Task saved = repo.save(validated(r).parentId(parentId).build());
        announce("CREATED", saved);
        return saved;
    }

    public List<Task> listSubtasks(int parentId) {
        get(parentId);   // 404 if the parent does not exist
        List<Task> out = new ArrayList<>();
        for (Task t : repo.findAll()) {
            if (t.getParentId() != null && t.getParentId() == parentId) out.add(t);
        }
        return out;
    }

    /** Checks (404 / 400) that a task may be broken down. Called before the model is asked anything. */
    public Task requireBreakdownable(int id) {
        Task t = get(id);
        requireTopLevel(t, "cannot be broken down");
        return t;
    }

    /** All-or-nothing: every request is validated first; nothing is saved if any item is bad. */
    public List<Task> saveSubtasks(Task parent, List<TaskRequest> requests) {
        List<Task> valid = new ArrayList<>();
        List<FieldIssue> issues = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            try {
                valid.add(validated(requests.get(i)).parentId(parent.getId()).build());
            } catch (ValidationException e) {
                for (FieldIssue f : e.getDetails()) {
                    issues.add(new FieldIssue("subtasks[" + i + "]." + f.getField(), f.getIssue()));
                }
            }
        }
        if (!issues.isEmpty()) throw new ValidationException(issues);
        List<Task> saved = new ArrayList<>();
        for (Task t : valid) {
            Task s = repo.save(t);
            saved.add(s);
            announce("CREATED", s);
        }
        return saved;
    }

    private void requireTopLevel(Task t, String what) {
        if (t.isSubtask()) throw new ValidationException("id", "task " + t.getId() + " is a subtask and " + what);
    }

    // ---------- Query: filter -> sort -> paginate ----------
    public Page search(TaskQuery q) {
        if (!q.getIssues().isEmpty()) throw new ValidationException(q.getIssues());
        List<Task> matched = new ArrayList<>();
        for (Task t : repo.findAll()) if (q.matches(t)) matched.add(t);
        List<Task> sorted = q.getSort().sort(matched);

        int total = sorted.size();
        int size = q.getPageSize();
        int totalPages = (total + size - 1) / size;
        int from = (int) Math.min((long) (q.getPage() - 1) * size, total);
        int to = Math.min(from + size, total);
        return new Page(new ArrayList<>(sorted.subList(from, to)), q.getPage(), size, total, totalPages);
    }

    // ---------- Validation ----------
    /** Validates raw input and returns a Builder; collects ALL problems before throwing. */
    private Task.Builder validated(TaskRequest r) {
        if (r == null) throw new ValidationException("body", "request is required");
        List<FieldIssue> issues = new ArrayList<>();

        if (isBlank(r.getTitle())) issues.add(new FieldIssue("title", "must not be empty"));
        if (isBlank(r.getDescription())) issues.add(new FieldIssue("description", "must not be empty"));

        boolean completed = false;
        if ("true".equals(r.getCompleted())) completed = true;
        else if (!"false".equals(r.getCompleted())) {
            issues.add(new FieldIssue("completed", "must be exactly \"true\" or \"false\""));
        }

        String due = r.getDueDate();
        if (due != null && !DateUtil.isValid(due)) {
            issues.add(new FieldIssue("dueDate", "must be a real date in YYYY-MM-DD format"));
        }

        Priority priority = null;
        if (r.getPriority() != null) {
            try {
                priority = Priority.valueOf(r.getPriority());
            } catch (IllegalArgumentException e) {
                issues.add(new FieldIssue("priority", "must be LOW, MEDIUM or HIGH"));
            }
        }

        if (!issues.isEmpty()) throw new ValidationException(issues);
        String recurrence = isBlank(r.getRecurrence()) ? null : r.getRecurrence().trim();
        return new Task.Builder(r.getTitle().trim(), r.getDescription().trim(), completed)
                .dueDate(due).priority(priority).recurrence(recurrence);
    }

    private static boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }
}

package api;

import exception.ApiException;
import exception.BadGatewayException;
import exception.ValidationException;
import model.Task;
import model.TaskRequest;
import parser.BreakdownStrategy;
import parser.ParsedTask;
import parser.TaskParser;
import service.IdempotencyStore;
import service.TaskQuery;
import service.TaskService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Public operations. Always returns an ApiResponse and never throws. */
public class TaskApi {
    private final TaskService service;
    private final TaskParser parser;
    private final BreakdownStrategy breakdown;
    private final Supplier<String> today;
    private final IdempotencyStore store = IdempotencyStore.getInstance();

    public TaskApi(TaskService service, TaskParser parser, BreakdownStrategy breakdown, Supplier<String> today) {
        this.service = service;
        this.parser = parser;
        this.breakdown = breakdown;
        this.today = today;
    }

    public TaskApi(TaskService service, TaskParser parser, BreakdownStrategy breakdown) {
        this(service, parser, breakdown, () -> LocalDate.now().toString());
    }

    // ---------- Step 2: CRUD ----------
    public ApiResponse createTask(TaskRequest req, String idempotencyKey) {
        String fp = "createTask|" + (req == null ? "null" : req.fingerprint());
        return keyed(idempotencyKey, fp, () -> created(service.create(req).toMap()));
    }

    public ApiResponse getTask(int id) {
        return run(() -> ok(service.get(id).toMap()));
    }

    public ApiResponse listTasks(TaskQuery query) {
        return run(() -> ok(service.search(query == null ? new TaskQuery.Builder().build() : query).toMap()));
    }

    public ApiResponse updateTask(int id, TaskRequest req) {
        return run(() -> ok(service.update(id, req).toMap()));
    }

    public ApiResponse completeTask(int id) {
        return run(() -> ok(service.complete(id).toMap()));
    }

    public ApiResponse deleteTask(int id) {
        return run(() -> {
            service.delete(id);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("deleted", id);
            return ok(body);
        });
    }

    // ---------- Step 4: AI-native creation ----------
    public ApiResponse createTaskFromText(String text, String idempotencyKey) {
        return keyed(idempotencyKey, "createTaskFromText|" + text, () -> {
            if (text == null || text.trim().isEmpty()) throw new ValidationException("text", "must not be empty");
            ParsedTask p = parser.parse(text, today.get());                 // 502/503 on failure
            TaskRequest req = new TaskRequest(p.getTitle(), p.getDescription(), "false",
                    p.getDueDate(), null, p.getRecurrence());
            try {
                return created(service.create(req).toMap());                // same validation as Step 3
            } catch (ValidationException e) {                               // never trust the model
                throw new BadGatewayException("Model output failed validation", e.getDetails());
            }
        });
    }

    // ---------- Step 5: subtasks ----------
    public ApiResponse createSubtask(int parentId, TaskRequest req) {
        return run(() -> created(service.createSubtask(parentId, req).toMap()));
    }

    public ApiResponse listSubtasks(int parentId) {
        return run(() -> ok(items(service.listSubtasks(parentId))));
    }

    public ApiResponse breakDownTask(int id, String idempotencyKey) {
        return keyed(idempotencyKey, "breakDownTask|" + id, () -> {
            Task parent = service.requireBreakdownable(id);                 // 404 / 400
            List<TaskRequest> proposed = breakdown.breakDown(parent);       // 502 / 503
            try {
                return created(items(service.saveSubtasks(parent, proposed)));
            } catch (ValidationException e) {                               // any bad item: save none
                throw new BadGatewayException("Model output failed validation", e.getDetails());
            }
        });
    }

    // ---------- helpers ----------
    /** try/catch in one place: ApiException -> error shape, anything else -> 500 in the same shape. */
    private ApiResponse run(Supplier<ApiResponse> op) {
        try {
            return op.get();
        } catch (ApiException e) {
            return ErrorResponseFactory.from(e);
        } catch (Exception e) {
            return ErrorResponseFactory.internal(e);
        }
    }

    /** Idempotent wrapper. Only successful responses are stored, because failures throw before store(). */
    private ApiResponse keyed(String key, String fingerprint, Supplier<ApiResponse> op) {
        return run(() -> {
            if (key == null || key.trim().isEmpty()) return op.get();
            synchronized (store) {                                         // retries cannot race each other
                ApiResponse previous = store.lookup(key, fingerprint);     // may throw 422
                if (previous != null) return previous;
                ApiResponse fresh = op.get();
                store.store(key, fingerprint, fresh);
                return fresh;
            }
        });
    }

    private static Map<String, Object> items(List<Task> tasks) {
        List<Object> list = new ArrayList<>();
        for (Task t : tasks) list.add(t.toMap());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", list);
        return m;
    }

    private static ApiResponse ok(Object body) { return new ApiResponse(200, body); }
    private static ApiResponse created(Object body) { return new ApiResponse(201, body); }
}

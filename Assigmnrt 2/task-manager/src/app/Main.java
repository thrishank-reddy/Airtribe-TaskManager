package app;

import api.ApiResponse;
import api.TaskApi;
import event.AuditTrailListener;
import event.ConsoleLogListener;
import model.Priority;
import model.Task;
import model.TaskRequest;
import parser.HttpLlmClient;
import parser.ParserFactory;
import repository.InMemoryTaskRepository;
import service.DueDateSort;
import service.IdempotencyStore;
import service.PrioritySort;
import service.TaskQuery;
import service.TaskService;

public class Main {
    private static final String TODAY = "2026-11-24";   // fixed so the demo output is reproducible
    private static final InMemoryTaskRepository repo = InMemoryTaskRepository.getInstance();

    public static void main(String[] args) {
        System.out.println("Task Manager started");

        boolean offline = !ParserFactory.keyPresent();
        System.out.println("LLM_API_KEY present: " + !offline
                + (offline ? "  (using rule-based parsers for the AI operations)" : ""));

        TaskService service = new TaskService(repo);
        AuditTrailListener audit = new AuditTrailListener();
        service.addListener(audit);
        HttpLlmClient llm = new HttpLlmClient();
        TaskApi api = new TaskApi(service, ParserFactory.create(llm, offline),
                ParserFactory.breakdown(llm, offline), () -> TODAY);

        step2and3(api);
        step4(service, api, offline);
        step5(api);
        step6(api);
        step7(api);
        step8(service, api, audit);
    }

    // ------------------------------------------------------------------ Step 2 + 3
    private static void step2and3(TaskApi api) {
        header("STEP 2/3: CRUD, validation and the error shape");
        show("createTask", api.createTask(new TaskRequest("Write report", "Quarterly report", "false", "2026-12-01", "HIGH"), null));
        show("getTask(1)", api.getTask(1));
        show("updateTask(1)", api.updateTask(1, new TaskRequest("Write final report", "Quarterly report v2", "false", "2026-12-05", "MEDIUM")));
        show("completeTask(1)", api.completeTask(1));
        show("listTasks()", api.listTasks(null));
        show("deleteTask(1)", api.deleteTask(1));
        show("getTask(1) after delete", api.getTask(1));
        show("empty title", api.createTask(new TaskRequest("  ", "x", "false", null, null), null));
        show("2026-02-30", api.createTask(new TaskRequest("A", "B", "false", "2026-02-30", null), null));
        show("leap day 2028-02-29", api.createTask(new TaskRequest("Leap", "B", "false", "2028-02-29", null), null));
        show("3 problems at once", api.createTask(new TaskRequest("", "", "yes", "2026-13-01", "URGENT"), null));
        show("update unknown id", api.updateTask(99, new TaskRequest("A", "B", "false", null, null)));
        repo.clear();
    }

    // ------------------------------------------------------------------ Step 4
    private static void step4(TaskService service, TaskApi offlineApi, boolean offline) {
        header("STEP 4: AI-native task creation");
        show("rule-based: tomorrow", offlineApi.createTaskFromText("Remind me to call the bank tomorrow", null));
        show("rule-based: monthly", offlineApi.createTaskFromText("Remind me to pay rent on the 1st of every month", null));

        String goodReply = "{\"title\":\"Pay rent\",\"description\":\"Pay the monthly rent\","
                + "\"dueDate\":\"2026-12-01\",\"recurrence\":\"monthly\"}";
        FakeLlmClient fake = new FakeLlmClient(goodReply);
        TaskApi fakeApi = new TaskApi(service, ParserFactory.create(fake, false), ParserFactory.breakdown(fake, false), () -> TODAY);
        show("LLM path (fake client)", fakeApi.createTaskFromText("Remind me to pay rent on the 1st of every month", null));

        TaskApi badApi = withClient(service, new FaultyLlmClient("{\"title\":\"\",\"description\":\"x\",\"dueDate\":\"2026-02-30\"}"));
        show("LLM bad output -> 502", badApi.createTaskFromText("do something", null));
        TaskApi downApi = withClient(service, FaultyLlmClient.throwing());
        show("LLM times out -> 502", downApi.createTaskFromText("do something", null));

        if (!ParserFactory.keyPresent()) {
            TaskApi noKeyApi = withClient(service, new HttpLlmClient());
            show("no LLM_API_KEY -> 503", noKeyApi.createTaskFromText("do something", null));
        }
        printRepo("repository after step 4 (only the 3 valid tasks; bad output and timeout saved nothing)");
        repo.clear();
        IdempotencyStore.getInstance().clear();
    }

    // ------------------------------------------------------------------ Step 5
    private static void step5(TaskApi api) {
        header("STEP 5: subtasks and breakdown");
        show("create parent", api.createTask(new TaskRequest("Plan party", "Birthday party", "false", "2026-12-20", "HIGH"), null));
        show("createSubtask(1)", api.createSubtask(1, new TaskRequest("Book venue", "Find a hall", "false", null, "MEDIUM")));
        show("subtask of subtask", api.createSubtask(2, new TaskRequest("X", "Y", "false", null, null)));
        show("create parent 2", api.createTask(new TaskRequest("Buy cake, send invites and book music", "Party chores", "false", null, null), null));
        show("breakDownTask(3)", api.breakDownTask(3, null));
        show("breakDownTask on a subtask", api.breakDownTask(2, null));
        show("listSubtasks(1)", api.listSubtasks(1));
        printRepo("repository BEFORE deleting task 3");
        show("deleteTask(3)", api.deleteTask(3));
        printRepo("repository AFTER deleting task 3 (its subtasks are gone too)");
        repo.clear();
        IdempotencyStore.getInstance().clear();
    }

    // ------------------------------------------------------------------ Step 6
    private static void step6(TaskApi api) {
        header("STEP 6: idempotent creation");
        TaskRequest r = new TaskRequest("Pay electricity", "Bill due", "false", "2026-12-10", "HIGH");
        show("call 1 (key k-1)", api.createTask(r, "k-1"));
        show("call 2 (key k-1, same request)", api.createTask(r, "k-1"));
        printRepo("repository: only ONE task exists");
        show("key k-1, DIFFERENT request", api.createTask(new TaskRequest("Other", "Other", "false", null, null), "k-1"));
        show("bad input with key k-2", api.createTask(new TaskRequest("", "d", "false", null, null), "k-2"));
        show("fixed input, same key k-2", api.createTask(new TaskRequest("Fixed", "d", "false", null, null), "k-2"));
        printRepo("repository after the retry-with-fix");
        repo.clear();
        IdempotencyStore.getInstance().clear();
    }

    // ------------------------------------------------------------------ Step 7
    private static void step7(TaskApi api) {
        header("STEP 7: filtering, search, sorting, pagination");
        api.createTask(new TaskRequest("Write report", "Quarterly numbers", "false", "2026-12-03", "HIGH"), null);
        api.createTask(new TaskRequest("Report bugs", "Send to dev team", "false", "2026-12-01", "LOW"), null);
        api.createTask(new TaskRequest("Annual report", "Draft for the board", "false", "2026-12-15", "MEDIUM"), null);
        api.createTask(new TaskRequest("Buy milk", "Groceries", "true", "2026-11-30", "LOW"), null);
        api.createTask(new TaskRequest("Team report review", "Review the report", "false", null, "HIGH"), null);
        TaskQuery q = new TaskQuery.Builder()
                .status(false).keyword("report").dueBefore("2026-12-31")
                .sortBy(new DueDateSort(false)).page(1).pageSize(2).build();
        show("not completed + 'report' + due<=2026-12-31, by due date, page 1 of size 2", api.listTasks(q));
        TaskQuery q2 = new TaskQuery.Builder()
                .status(false).keyword("report").dueBefore("2026-12-31")
                .sortBy(new DueDateSort(false)).page(2).pageSize(2).build();
        show("same filters, page 2", api.listTasks(q2));
        TaskQuery q3 = new TaskQuery.Builder().sortBy(new PrioritySort(true)).pageSize(3).build();
        show("all tasks, priority HIGH first, size 3", api.listTasks(q3));
        show("page beyond the last page", api.listTasks(new TaskQuery.Builder().page(9).pageSize(2).build()));
        show("page 0 -> 400", api.listTasks(new TaskQuery.Builder().page(0).build()));
        repo.clear();
    }

    // ------------------------------------------------------------------ Step 8
    private static void step8(TaskService service, TaskApi api, AuditTrailListener audit) {
        header("STEP 8: events (Observer)");
        ConsoleLogListener log = new ConsoleLogListener();
        service.addListener(log);
        api.createTask(new TaskRequest("Observe me", "first", "false", null, null), null);
        api.completeTask(1);
        System.out.println("-- removing ConsoleLogListener; the audit listener stays attached --");
        service.removeListener(log);
        api.createTask(new TaskRequest("Silent", "no console output", "false", null, null), null);
        api.deleteTask(1);
        System.out.println("AuditTrailListener counts for the whole run: " + audit.getCounts());
        repo.clear();
    }

    // ------------------------------------------------------------------ helpers
    private static TaskApi withClient(TaskService service, parser.LlmClient client) {
        return new TaskApi(service, ParserFactory.create(client, false), ParserFactory.breakdown(client, false), () -> TODAY);
    }

    private static void header(String t) { System.out.println("\n===== " + t + " ====="); }

    private static void show(String label, ApiResponse r) { System.out.println(label + "\n   -> " + r); }

    private static void printRepo(String label) {
        System.out.println(label + ":");
        if (repo.findAll().isEmpty()) System.out.println("   (empty)");
        for (Task t : repo.findAll()) {
            System.out.println("   #" + t.getId() + " " + t.getTitle()
                    + (t.getParentId() == null ? "" : "  (subtask of #" + t.getParentId() + ")"));
        }
    }
}

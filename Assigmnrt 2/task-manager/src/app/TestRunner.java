package app;

import api.ApiResponse;
import api.TaskApi;
import event.AuditTrailListener;
import model.Priority;
import model.TaskRequest;
import parser.HttpLlmClient;
import parser.LlmClient;
import parser.ParserFactory;
import parser.SimpleJson;
import repository.InMemoryTaskRepository;
import service.DueDateSort;
import service.IdempotencyStore;
import service.TaskQuery;
import service.TaskService;
import java.util.List;
import java.util.Map;

/** Runs without an API key or internet: the real model is replaced by fakes. */
public class TestRunner {
    private static final String TODAY = "2026-11-24";
    private static final InMemoryTaskRepository repo = InMemoryTaskRepository.getInstance();
    private static int passed = 0, failed = 0;

    private static TaskService service;
    private static TaskApi api;

    public static void main(String[] args) {
        validationTests();
        crudAndNotFoundTests();
        idempotencyTests();
        aiCreationTests();
        subtaskAndBreakdownTests();
        queryTests();
        observerTests();
        System.out.println("\nRESULT: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ setup helpers
    private static void fresh(LlmClient client, boolean offline) {
        repo.clear();
        IdempotencyStore.getInstance().clear();
        service = new TaskService(repo);
        api = new TaskApi(service, ParserFactory.create(client, offline),
                ParserFactory.breakdown(client, offline), () -> TODAY);
    }
    private static void fresh() { fresh(new FakeLlmClient("{}"), true); }

    private static TaskRequest ok(String title) { return new TaskRequest(title, "desc", "false", null, null); }
    private static TaskRequest req(String t, String d, String c, String due, String p) { return new TaskRequest(t, d, c, due, p); }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> json(ApiResponse r) { return (Map<String, Object>) SimpleJson.parse(r.toJson()); }

    /** The one consistent error shape: error.code and error.message are Strings, error.details is a list. */
    private static boolean errorShape(ApiResponse r, int status, String code) {
        if (r.getStatus() != status) return false;
        Object err = json(r).get("error");
        if (!(err instanceof Map)) return false;
        Map<?, ?> e = (Map<?, ?>) err;
        return code.equals(e.get("code")) && e.get("message") instanceof String && e.get("details") instanceof List;
    }

    private static int detailCount(ApiResponse r) {
        return ((List<?>) ((Map<?, ?>) json(r).get("error")).get("details")).size();
    }

    private static void check(String name, boolean cond) {
        if (cond) passed++; else failed++;
        System.out.println((cond ? "PASS  " : "FAIL  ") + name);
    }

    // ------------------------------------------------------------------ Step 3
    private static void validationTests() {
        System.out.println("--- validation ---");
        fresh();
        check("valid task -> 201", api.createTask(ok("Pay rent"), null).getStatus() == 201);
        check("empty title -> 400 shape", errorShape(api.createTask(req("", "d", "false", null, null), null), 400, "VALIDATION_ERROR"));
        check("blank (spaces) title -> 400", api.createTask(req("   ", "d", "false", null, null), null).getStatus() == 400);
        check("null title -> 400", api.createTask(req(null, "d", "false", null, null), null).getStatus() == 400);
        check("blank description -> 400", api.createTask(req("t", "  ", "false", null, null), null).getStatus() == 400);
        check("completed \"yes\" -> 400", api.createTask(req("t", "d", "yes", null, null), null).getStatus() == 400);
        check("completed \"TRUE\" (wrong case) -> 400", api.createTask(req("t", "d", "TRUE", null, null), null).getStatus() == 400);
        check("completed null -> 400", api.createTask(req("t", "d", null, null, null), null).getStatus() == 400);
        check("completed \"true\" accepted", api.createTask(req("t", "d", "true", null, null), null).getStatus() == 201);
        check("dueDate 2026-02-30 rejected", api.createTask(req("t", "d", "false", "2026-02-30", null), null).getStatus() == 400);
        check("dueDate 2023-02-29 rejected (not a leap year)", api.createTask(req("t", "d", "false", "2023-02-29", null), null).getStatus() == 400);
        check("dueDate 2024-02-29 accepted (leap year)", api.createTask(req("t", "d", "false", "2024-02-29", null), null).getStatus() == 201);
        check("dueDate 1900-02-29 rejected (century, not leap)", api.createTask(req("t", "d", "false", "1900-02-29", null), null).getStatus() == 400);
        check("dueDate 2000-02-29 accepted (divisible by 400)", api.createTask(req("t", "d", "false", "2000-02-29", null), null).getStatus() == 201);
        check("dueDate 2026-04-31 rejected", api.createTask(req("t", "d", "false", "2026-04-31", null), null).getStatus() == 400);
        check("dueDate 2026-13-01 rejected", api.createTask(req("t", "d", "false", "2026-13-01", null), null).getStatus() == 400);
        check("dueDate 26-1-5 (wrong format) rejected", api.createTask(req("t", "d", "false", "26-1-5", null), null).getStatus() == 400);
        check("dueDate \"tomorrow\" rejected", api.createTask(req("t", "d", "false", "tomorrow", null), null).getStatus() == 400);
        check("priority URGENT rejected", api.createTask(req("t", "d", "false", null, "URGENT"), null).getStatus() == 400);
        check("priority lowercase rejected", api.createTask(req("t", "d", "false", null, "low"), null).getStatus() == 400);
        check("priority HIGH accepted", api.createTask(req("t", "d", "false", null, "HIGH"), null).getStatus() == 201);
        check("5 problems reported at once", detailCount(api.createTask(req("", "", "x", "2026-13-01", "URGENT"), null)) == 5);
        check("null request -> 400, not a crash", api.createTask(null, null).getStatus() == 400);
    }

    // ------------------------------------------------------------------ Step 2
    private static void crudAndNotFoundTests() {
        System.out.println("--- CRUD and 404 ---");
        fresh();
        api.createTask(ok("A"), null);
        check("getTask known id -> 200", api.getTask(1).getStatus() == 200);
        check("getTask unknown id -> 404 shape", errorShape(api.getTask(42), 404, "NOT_FOUND"));
        check("updateTask unknown id -> 404", errorShape(api.updateTask(42, ok("x")), 404, "NOT_FOUND"));
        check("completeTask unknown id -> 404", errorShape(api.completeTask(42), 404, "NOT_FOUND"));
        check("deleteTask unknown id -> 404", errorShape(api.deleteTask(42), 404, "NOT_FOUND"));
        check("updateTask valid -> 200 and new title", "B".equals(json(api.updateTask(1, ok("B"))).get("title")));
        check("updateTask invalid -> 400, task unchanged",
                api.updateTask(1, req("", "d", "false", null, null)).getStatus() == 400 && "B".equals(json(api.getTask(1)).get("title")));
        check("completeTask -> completed true", Boolean.TRUE.equals(json(api.completeTask(1)).get("completed")));
        check("deleteTask -> 200 then 404", api.deleteTask(1).getStatus() == 200 && api.getTask(1).getStatus() == 404);
    }

    // ------------------------------------------------------------------ Step 6
    private static void idempotencyTests() {
        System.out.println("--- idempotency ---");
        fresh();
        TaskRequest r = ok("Pay rent");
        ApiResponse a = api.createTask(r, "key-1");
        ApiResponse b = api.createTask(r, "key-1");
        check("same key + same request -> same stored response", a.getStatus() == 201 && a.toJson().equals(b.toJson()));
        check("...and only ONE task exists", repo.findAll().size() == 1);
        check("same key + different request -> 422 shape", errorShape(api.createTask(ok("Other"), "key-1"), 422, "IDEMPOTENCY_CONFLICT"));
        check("...and nothing new was created", repo.findAll().size() == 1);
        check("same key reused for another operation -> 422", api.createTaskFromText("Remind me to call mum tomorrow", "key-1").getStatus() == 422);
        ApiResponse bad = api.createTask(req("", "d", "false", null, null), "key-2");
        ApiResponse fixed = api.createTask(ok("Fixed"), "key-2");
        check("failed request is not stored: retry with fixed input works", bad.getStatus() == 400 && fixed.getStatus() == 201);
        api.createTask(ok("N"), null);
        api.createTask(ok("N"), null);
        check("no key -> every call creates a task", repo.findAll().size() == 4);
        api.createTask(ok("Blank key"), "  ");
        api.createTask(ok("Blank key"), "  ");
        check("blank key behaves like no key", repo.findAll().size() == 6);
    }

    // ------------------------------------------------------------------ Step 4
    private static void aiCreationTests() {
        System.out.println("--- AI task creation (fakes only) ---");
        String good = "{\"title\":\"Pay rent\",\"description\":\"Pay monthly rent\",\"dueDate\":\"2026-12-01\",\"recurrence\":\"monthly\"}";
        FakeLlmClient fake = new FakeLlmClient(good);
        fresh(fake, false);
        ApiResponse r = api.createTaskFromText("Remind me to pay rent on the 1st of every month", null);
        check("good model reply -> 201", r.getStatus() == 201);
        check("fields copied from the reply", "2026-12-01".equals(json(r).get("dueDate")) && "monthly".equals(json(r).get("recurrence")));
        check("prompt contains today's date", fake.getLastPrompt().contains(TODAY));

        FakeLlmClient counted = new FakeLlmClient(good);
        fresh(counted, false);
        api.createTaskFromText("pay rent", "ai-1");
        api.createTaskFromText("pay rent", "ai-1");
        check("repeated key: the fake model is called only once", counted.getCalls() == 1);
        check("repeated key: only one task saved", repo.findAll().size() == 1);
        check("same key, different text -> 422", api.createTaskFromText("something else", "ai-1").getStatus() == 422);
        check("blank text -> 400", api.createTaskFromText("   ", null).getStatus() == 400);
        check("null text -> 400", api.createTaskFromText(null, null).getStatus() == 400);

        String[][] bad = {
            {"empty title", "{\"title\":\"\",\"description\":\"d\",\"dueDate\":null}"},
            {"missing title", "{\"description\":\"d\"}"},
            {"blank description", "{\"title\":\"t\",\"description\":\"  \"}"},
            {"impossible date", "{\"title\":\"t\",\"description\":\"d\",\"dueDate\":\"2026-02-30\"}"},
            {"date in wrong format", "{\"title\":\"t\",\"description\":\"d\",\"dueDate\":\"next friday\"}"},
            {"wrong type (title is a number)", "{\"title\":123,\"description\":\"d\"}"},
            {"wrong type (date is an object)", "{\"title\":\"t\",\"description\":\"d\",\"dueDate\":{\"a\":1}}"},
            {"malformed text, not JSON", "Sure! Here is your task: pay rent"},
            {"truncated JSON", "{\"title\":\"t\",\"descr"},
            {"JSON array instead of object", "[1,2,3]"},
            {"empty reply", ""},
        };
        for (String[] c : bad) {
            fresh(new FaultyLlmClient(c[1]), false);
            ApiResponse x = api.createTaskFromText("do something", null);
            check("bad model output (" + c[0] + ") -> 502 and nothing saved",
                    errorShape(x, 502, "BAD_GATEWAY") && repo.findAll().isEmpty());
        }
        fresh(FaultyLlmClient.throwing(), false);
        check("model call throws/times out -> 502 and nothing saved",
                errorShape(api.createTaskFromText("do something", null), 502, "BAD_GATEWAY") && repo.findAll().isEmpty());

        fresh(new FakeLlmClient("```json\n" + good + "\n```"), false);
        check("model wraps JSON in a code fence -> still accepted", api.createTaskFromText("x", null).getStatus() == 201);

        FaultyLlmClient failing = new FaultyLlmClient("garbage");
        fresh(failing, false);
        api.createTaskFromText("x", "retry-key");
        api.createTaskFromText("x", "retry-key");
        check("failed AI call is not stored (retry calls the model again)", failing.getCalls() == 2);

        if (!ParserFactory.keyPresent()) {
            fresh(new HttpLlmClient(), false);
            check("no LLM_API_KEY -> 503 shape, no crash", errorShape(api.createTaskFromText("x", null), 503, "SERVICE_UNAVAILABLE"));
        } else {
            System.out.println("SKIP  503 test (LLM_API_KEY is set in this environment)");
        }

        fresh();
        ApiResponse tomorrow = api.createTaskFromText("Remind me to call the bank tomorrow", null);
        check("rule-based: 'tomorrow' -> 2026-11-25", "2026-11-25".equals(json(tomorrow).get("dueDate")));
        ApiResponse rent = api.createTaskFromText("Remind me to pay rent on the 1st of every month", null);
        check("rule-based: '1st' + 'every month' -> 2026-12-01 monthly",
                "2026-12-01".equals(json(rent).get("dueDate")) && "monthly".equals(json(rent).get("recurrence")));
        check("rule-based: plain text, no date -> 201 with null date", json(api.createTaskFromText("Water the plants", null)).get("dueDate") == null);
        check("rule-based: '31st' skips 30-day November -> 2026-12-31",
                "2026-12-31".equals(json(api.createTaskFromText("pay on the 31st", null)).get("dueDate")));
    }

    // ------------------------------------------------------------------ Step 5
    private static void subtaskAndBreakdownTests() {
        System.out.println("--- subtasks and breakdown ---");
        fresh();
        api.createTask(ok("Parent"), null);
        ApiResponse sub = api.createSubtask(1, ok("Child"));
        check("createSubtask -> 201 with parentId", sub.getStatus() == 201 && ((Number) json(sub).get("parentId")).intValue() == 1);
        check("createSubtask unknown parent -> 404", errorShape(api.createSubtask(99, ok("x")), 404, "NOT_FOUND"));
        check("createSubtask invalid request -> 400", api.createSubtask(1, ok("")).getStatus() == 400);
        check("subtask of a subtask -> 400", errorShape(api.createSubtask(2, ok("x")), 400, "VALIDATION_ERROR"));
        check("listSubtasks -> the child", ((List<?>) json(api.listSubtasks(1)).get("items")).size() == 1);
        check("listSubtasks unknown parent -> 404", api.listSubtasks(99).getStatus() == 404);
        check("breakDownTask on a subtask -> 400", errorShape(api.breakDownTask(2, null), 400, "VALIDATION_ERROR"));
        check("breakDownTask unknown id -> 404", api.breakDownTask(99, null).getStatus() == 404);
        api.deleteTask(1);
        check("deleting the parent deletes its subtasks", repo.findAll().isEmpty());

        String lines = "Draft outline|Write the outline\nWrite body|Write every section\nProofread|Check spelling";
        FakeLlmClient fake = new FakeLlmClient(lines);
        fresh(fake, false);
        api.createTask(ok("Write essay"), null);
        ApiResponse br = api.breakDownTask(1, "bd-1");
        check("LLM breakdown -> 201 with 3 subtasks", br.getStatus() == 201 && ((List<?>) json(br).get("items")).size() == 3);
        api.breakDownTask(1, "bd-1");
        check("repeated key: model called once, still 4 tasks", fake.getCalls() == 1 && repo.findAll().size() == 4);
        check("breakdown same key, different task -> 422", api.breakDownTask(2, "bd-1").getStatus() == 422);

        fresh(new FakeLlmClient("- Draft outline|Write it\n\n- Proofread|Check spelling\n"), false);
        api.createTask(ok("Essay"), null);
        check("bullets and blank lines tolerated", api.breakDownTask(1, null).getStatus() == 201 && repo.findAll().size() == 3);

        String[][] bad = {
            {"one item has an empty title", "Good one|ok\n|no title here"},
            {"one item has an empty description", "Good one|ok\nBad one|"},
            {"line without the | separator", "Good one|ok\nthis line has no separator"},
            {"empty reply", ""},
            {"only whitespace", "  \n \n"},
        };
        for (String[] c : bad) {
            fresh(new FaultyLlmClient(c[1]), false);
            api.createTask(ok("Essay"), null);
            ApiResponse x = api.breakDownTask(1, null);
            check("bad breakdown (" + c[0] + ") -> 502, none saved", errorShape(x, 502, "BAD_GATEWAY") && repo.findAll().size() == 1);
        }
        fresh(FaultyLlmClient.throwing(), false);
        api.createTask(ok("Essay"), null);
        check("breakdown model times out -> 502, none saved", api.breakDownTask(1, null).getStatus() == 502 && repo.findAll().size() == 1);

        fresh();
        api.createTask(ok("Buy cake, send invites and book music"), null);
        check("rule-based breakdown splits on commas and 'and'", ((List<?>) json(api.breakDownTask(1, null)).get("items")).size() == 3);
        api.createTask(ok("Singleword"), null);
        check("rule-based: nothing to split -> 400, none saved", api.breakDownTask(5, null).getStatus() == 400 && repo.findAll().size() == 5);
    }

    // ------------------------------------------------------------------ Step 7
    private static void queryTests() {
        System.out.println("--- filter, search, sort, paginate ---");
        fresh();
        api.createTask(req("Write report", "numbers", "false", "2026-12-03", "HIGH"), null);
        api.createTask(req("Report bugs", "to the dev team", "false", "2026-12-01", "LOW"), null);
        api.createTask(req("Annual report", "for the board", "false", "2026-12-15", "MEDIUM"), null);
        api.createTask(req("Buy milk", "groceries", "true", "2026-11-30", "LOW"), null);
        api.createTask(req("Review report", "check it", "false", null, "HIGH"), null);

        TaskQuery all = new TaskQuery.Builder().build();
        check("default query returns all 5", ((Number) json(api.listTasks(all)).get("totalItems")).intValue() == 5);
        check("null query behaves like the default", api.listTasks(null).getStatus() == 200);
        check("status filter (completed)", total(new TaskQuery.Builder().status(true).build()) == 1);
        check("priority filter HIGH", total(new TaskQuery.Builder().priority(Priority.HIGH).build()) == 2);
        check("keyword is case-insensitive and searches description", total(new TaskQuery.Builder().keyword("DEV TEAM").build()) == 1);
        check("dueBefore excludes tasks without a due date", total(new TaskQuery.Builder().dueBefore("2026-12-31").build()) == 4);
        check("empty result is 200 with an empty list", total(new TaskQuery.Builder().keyword("zzz").build()) == 0);

        TaskQuery combined = new TaskQuery.Builder().status(false).keyword("report").dueBefore("2026-12-31")
                .sortBy(new DueDateSort(false)).page(1).pageSize(2).build();
        Map<String, Object> p1 = json(api.listTasks(combined));
        List<?> items = (List<?>) p1.get("items");
        check("filter+search+sort+paginate together: page 1 has 2 of 3, earliest due first",
                items.size() == 2 && "Report bugs".equals(((Map<?, ?>) items.get(0)).get("title"))
                        && ((Number) p1.get("totalItems")).intValue() == 3 && ((Number) p1.get("totalPages")).intValue() == 2);
        TaskQuery page2 = new TaskQuery.Builder().status(false).keyword("report").dueBefore("2026-12-31")
                .sortBy(new DueDateSort(false)).page(2).pageSize(2).build();
        check("page 2 holds the last item", ((List<?>) json(api.listTasks(page2)).get("items")).size() == 1);
        check("page beyond the last page -> 200, empty items",
                api.listTasks(new TaskQuery.Builder().page(50).pageSize(2).build()).getStatus() == 200
                        && ((List<?>) json(api.listTasks(new TaskQuery.Builder().page(50).pageSize(2).build())).get("items")).isEmpty());
        check("page 0 -> 400", errorShape(api.listTasks(new TaskQuery.Builder().page(0).build()), 400, "VALIDATION_ERROR"));
        check("pageSize 0 -> 400", api.listTasks(new TaskQuery.Builder().pageSize(0).build()).getStatus() == 400);
        check("pageSize 101 -> 400", api.listTasks(new TaskQuery.Builder().pageSize(101).build()).getStatus() == 400);
        check("bad dueBefore date -> 400", api.listTasks(new TaskQuery.Builder().dueBefore("2026-02-30").build()).getStatus() == 400);
        check("tasks without a due date sort last (ascending)",
                lastTitle(new TaskQuery.Builder().sortBy(new DueDateSort(false)).build()).equals("Review report"));
        check("tasks without a due date sort last (descending)",
                lastTitle(new TaskQuery.Builder().sortBy(new DueDateSort(true)).build()).equals("Review report"));
    }

    private static int total(TaskQuery q) { return ((Number) json(api.listTasks(q)).get("totalItems")).intValue(); }

    private static String lastTitle(TaskQuery q) {
        List<?> items = (List<?>) json(api.listTasks(q)).get("items");
        return (String) ((Map<?, ?>) items.get(items.size() - 1)).get("title");
    }

    // ------------------------------------------------------------------ Step 8
    private static void observerTests() {
        System.out.println("--- observer ---");
        fresh();
        AuditTrailListener a = new AuditTrailListener();
        AuditTrailListener b = new AuditTrailListener();
        service.addListener(a);
        service.addListener(b);
        api.createTask(ok("T"), null);
        api.updateTask(1, ok("T2"));
        api.completeTask(1);
        api.deleteTask(1);
        check("created/updated/completed/deleted are each announced once",
                a.count("CREATED") == 1 && a.count("UPDATED") == 1 && a.count("COMPLETED") == 1 && a.count("DELETED") == 1);
        check("every listener is notified", b.count("CREATED") == 1);
        service.removeListener(b);
        api.createTask(ok("T3"), null);
        check("removed listener stops receiving events", b.count("CREATED") == 1 && a.count("CREATED") == 2);
        int before = a.count("CREATED");
        api.createTask(ok(""), null);
        check("failed create announces nothing", a.count("CREATED") == before);
        api.completeTask(2);
        api.completeTask(2);
        check("completing an already-completed task announces once", a.count("COMPLETED") == 2);
        api.createTask(ok("P"), null);
        api.createSubtask(3, ok("S"));
        int deletedBefore = a.count("DELETED");
        api.deleteTask(3);
        check("deleting a parent announces DELETED for parent and subtask", a.count("DELETED") == deletedBefore + 2);
    }
}

# Task Manager: an AI-native task manager in plain Java

## 1. Overview

A task manager written in plain Java 17 with **no external libraries and no web framework**. An LLM turns plain English such as "Remind me to pay rent on the 1st of every month" into a structured task, and can break a big task into subtasks. The service supports subtasks, safe retries (idempotency), validation with one consistent error shape, filtering, search, sorting and pagination, and events.

The service behaves like a REST API without HTTP: each operation is a Java method on `TaskApi` that returns an `ApiResponse` holding a status code (200, 201, 400, 404, 422, 502, 503; 500 for unexpected bugs) and a JSON body. If the course later adds Spring Boot, the same service classes can sit behind real endpoints unchanged.

### Package structure

```
src/
  model/       Task (immutable, Builder), TaskRequest, Priority, Page
  repository/  TaskRepository (interface), InMemoryTaskRepository (Singleton)
  service/     TaskService, IdempotencyStore (Singleton), DateUtil,
               TaskQuery (Builder), TaskFilter + 4 filters, SortStrategy + 4 sorts
  parser/      TaskParser (Strategy), LlmTaskParser, RuleBasedTaskParser,
               BreakdownStrategy, LlmBreakdownStrategy, RuleBasedBreakdownStrategy,
               ParserFactory, LlmClient, HttpLlmClient, SimpleJson, ParsedTask
  event/       TaskEventListener, ConsoleLogListener, AuditTrailListener
  exception/   ApiException + Validation / NotFound / Conflict / BadGateway /
               ServiceUnavailable exceptions, FieldIssue
  api/         TaskApi, ApiResponse, ErrorResponseFactory
  app/         Main, TestRunner, FakeLlmClient, FaultyLlmClient
```

Dependencies point inwards: `TaskApi` calls `TaskService`; `TaskService` depends on the `TaskRepository` interface, never on the in-memory class (Dependency Inversion).

## 2. Setup

* **JDK 17 or newer** (developed and tested on JDK 21). No other installs.
* **Compile** (Linux / macOS): `javac -d out $(find src -name '*.java')`
* **Compile** (Windows): `dir /s /b src\*.java > sources.txt` then `javac -d out @sources.txt`
* **Run the demo:** `java -cp out app.Main`
* **Run the tests:** `java -cp out app.TestRunner` (prints PASS or FAIL per case; needs no key and no internet)
* **API key (optional):** the AI operations read `System.getenv("LLM_API_KEY")`. Linux / macOS: `export LLM_API_KEY=your-key`. Windows PowerShell: `$env:LLM_API_KEY="your-key"`. In IntelliJ: Run > Edit Configurations > Environment variables. Never commit a key; `.env` is in `.gitignore`.
* Without a key, `Main` uses the rule-based parsers, and an LLM-backed `TaskApi` answers **503** in the standard error shape instead of crashing.
* `HttpLlmClient` is a small stand-in for the instructor's `LlmClient`. To use the instructor's class, make it implement the one-method `LlmClient` interface and pass it to `ParserFactory`.

## 3. API operations

All operations are methods on `TaskApi`. `TaskRequest` carries raw `String` values: title, description, completed, dueDate, priority (plus an optional recurrence that the AI parsers fill in). An idempotency key may always be `null`. Any unexpected exception becomes a **500** in the same error shape.

| Operation | Parameters | Success | Error statuses |
|---|---|---|---|
| createTask | TaskRequest request, String idempotencyKey | 201 | 400, 422 |
| getTask | int id | 200 | 404 |
| listTasks | TaskQuery query (null = defaults) | 200 | 400 |
| updateTask | int id, TaskRequest request | 200 | 400, 404 |
| completeTask | int id | 200 | 404 |
| deleteTask | int id | 200 | 404 |
| createTaskFromText | String text, String idempotencyKey | 201 | 400, 422, 502, 503 |
| createSubtask | int parentId, TaskRequest request | 201 | 400, 404 |
| listSubtasks | int parentId | 200 | 404 |
| breakDownTask | int id, String idempotencyKey | 201 | 400, 404, 422, 502, 503 |

### Examples (real output from `Main`)

**createTask**

```
api.createTask(new TaskRequest("Write report", "Quarterly report", "false", "2026-12-01", "HIGH"), null)
HTTP 201 {"id":1,"title":"Write report","description":"Quarterly report","completed":false,"dueDate":"2026-12-01","priority":"HIGH","parentId":null,"recurrence":null}
```

**getTask**

```
api.getTask(1)
HTTP 200 {"id":1,"title":"Write report","description":"Quarterly report","completed":false,"dueDate":"2026-12-01","priority":"HIGH","parentId":null,"recurrence":null}
api.getTask(1)   // after it was deleted
HTTP 404 {"error":{"code":"NOT_FOUND","message":"Task 1 not found","details":[]}}
```

**updateTask**

```
api.updateTask(1, new TaskRequest("Write final report", "Quarterly report v2", "false", "2026-12-05", "MEDIUM"))
HTTP 200 {"id":1,"title":"Write final report","description":"Quarterly report v2","completed":false,"dueDate":"2026-12-05","priority":"MEDIUM","parentId":null,"recurrence":null}
```

**completeTask**

```
api.completeTask(1)
HTTP 200 {"id":1,"title":"Write final report","description":"Quarterly report v2","completed":true,"dueDate":"2026-12-05","priority":"MEDIUM","parentId":null,"recurrence":null}
```

**deleteTask** (deleting a parent also deletes its subtasks)

```
api.deleteTask(1)
HTTP 200 {"deleted":1}
```

**Validation error** (several problems are reported at once)

```
api.createTask(new TaskRequest("", "", "yes", "2026-13-01", "URGENT"), null)
HTTP 400 {"error":{"code":"VALIDATION_ERROR","message":"Validation failed","details":[{"field":"title","issue":"must not be empty"},{"field":"description","issue":"must not be empty"},{"field":"completed","issue":"must be exactly \"true\" or \"false\""},{"field":"dueDate","issue":"must be a real date in YYYY-MM-DD format"},{"field":"priority","issue":"must be LOW, MEDIUM or HIGH"}]}}
```

**listTasks** (filter + search + sort + paginate in one call)

```
TaskQuery q = new TaskQuery.Builder().status(false).keyword("report").dueBefore("2026-12-31")
        .sortBy(new DueDateSort(false)).page(1).pageSize(2).build();
api.listTasks(q)
HTTP 200 {"items":[{"id":2,"title":"Report bugs",...,"dueDate":"2026-12-01","priority":"LOW",...},{"id":1,"title":"Write report",...,"dueDate":"2026-12-03","priority":"HIGH",...}],"page":1,"pageSize":2,"totalItems":3,"totalPages":2}
```

A page beyond the last page is not an error: `HTTP 200 {"items":[],"page":9,"pageSize":2,"totalItems":5,"totalPages":3}`. Page 0 returns a 400 with `{"field":"page","issue":"must be 1 or greater"}`.

**createTaskFromText** (AI task creation)

```
api.createTaskFromText("Remind me to pay rent on the 1st of every month", null)    // LLM path, fake client in the demo
HTTP 201 {"id":3,"title":"Pay rent","description":"Pay the monthly rent","completed":false,"dueDate":"2026-12-01","priority":null,"parentId":null,"recurrence":"monthly"}

api.createTaskFromText("do something", null)    // model returned an empty title and 2026-02-30
HTTP 502 {"error":{"code":"BAD_GATEWAY","message":"Model output failed validation","details":[{"field":"title","issue":"must not be empty"},{"field":"dueDate","issue":"must be a real date in YYYY-MM-DD format"}]}}

api.createTaskFromText("do something", null)    // LLM_API_KEY not set
HTTP 503 {"error":{"code":"SERVICE_UNAVAILABLE","message":"LLM_API_KEY is not set; AI features are unavailable","details":[]}}
```

**createSubtask** and **listSubtasks**

```
api.createSubtask(1, new TaskRequest("Book venue", "Find a hall", "false", null, "MEDIUM"))
HTTP 201 {"id":2,"title":"Book venue","description":"Find a hall","completed":false,"dueDate":null,"priority":"MEDIUM","parentId":1,"recurrence":null}

api.createSubtask(2, ...)    // task 2 is itself a subtask
HTTP 400 {"error":{"code":"VALIDATION_ERROR","message":"Validation failed","details":[{"field":"id","issue":"task 2 is a subtask and cannot be given subtasks"}]}}

api.listSubtasks(1)
HTTP 200 {"items":[{"id":2,"title":"Book venue","description":"Find a hall","completed":false,"dueDate":null,"priority":"MEDIUM","parentId":1,"recurrence":null}]}
```

**breakDownTask** (rule-based strategy in the demo; the LLM strategy returns the same shape)

```
api.breakDownTask(3, null)    // task 3 is "Buy cake, send invites and book music"
HTTP 201 {"items":[{"id":4,"title":"Buy cake",...,"parentId":3,...},{"id":5,"title":"send invites",...,"parentId":3,...},{"id":6,"title":"book music",...,"parentId":3,...}]}
```

**Idempotent creation** (same key twice gives one task)

```
api.createTask(r, "k-1")    HTTP 201 {"id":1,"title":"Pay electricity",...}
api.createTask(r, "k-1")    HTTP 201 {"id":1,"title":"Pay electricity",...}      // stored response, nothing created
api.createTask(different, "k-1")
HTTP 422 {"error":{"code":"IDEMPOTENCY_CONFLICT","message":"Idempotency key \"k-1\" was already used with a different request","details":[]}}
```

## 4. Design patterns used

| Pattern | Where it is used |
|---|---|
| Builder | `Task.Builder` (title, description, completed required; the rest optional) and `TaskQuery.Builder` (every field optional) |
| Singleton | `InMemoryTaskRepository` and `IdempotencyStore` (private constructor, `getInstance()`, `synchronized` methods) |
| Factory | `ErrorResponseFactory.from(ApiException)` builds the error shape in one place; `ParserFactory` returns the LLM or the rule-based parser / breakdown strategy |
| Strategy | `TaskParser` (LLM or rules), `BreakdownStrategy` (LLM or rules), `SortStrategy` (4 sorts), `TaskFilter` (4 filters) |
| Observer | `TaskService` is the subject; `TaskEventListener` implementations (`ConsoleLogListener`, `AuditTrailListener`) react to CREATED, UPDATED, COMPLETED and DELETED |

SOLID in practice: **S**: validation lives in the service, error formatting in `ErrorResponseFactory`, HTTP-like concerns in `TaskApi`. **O**: a new filter or sort is a new class; `TaskQuery` and `TaskService` do not change. **D**: the service depends on `TaskRepository`, and the API on `TaskParser` / `BreakdownStrategy`.

### Plugging in another parser

```java
public interface TaskParser {
    ParsedTask parse(String text, String today);   // today is "YYYY-MM-DD"
}
```

Write a class that implements `TaskParser`, return a `ParsedTask` (title, description, dueDate, optional recurrence; any field may be null), and hand it to `new TaskApi(service, myParser, breakdown)`. Throw `BadGatewayException` if your parser cannot produce an answer. Whatever it returns is untrusted: `TaskApi` converts it to a `TaskRequest` and runs the normal validation, so a bad parser can never save a bad task.

## 5. Prompts and why they are written this way

**Task creation prompt** (`LlmTaskParser`)

```
You convert one casual to-do sentence into one task.
Today's date is <today> (format YYYY-MM-DD). Use it to resolve words like "tomorrow" or "next Friday".
Reply with ONLY a JSON object. No markdown, no commentary. Use exactly these keys:
  "title": short imperative string,
  "description": one-sentence string,
  "dueDate": "YYYY-MM-DD" or null,
  "recurrence": "daily", "weekly", "monthly" or null.
If the sentence gives no date, use null. Never invent details.
Sentence: <the user's text>
```

* Today's date is injected because a model cannot know it, and "next Friday" is meaningless without it.
* "ONLY a JSON object" and the exact key list make the reply easy to read with `SimpleJson`; a reply wrapped in a code fence is also tolerated.
* `null` for a missing date, plus "Never invent details", discourages the model from guessing a date the user never gave.
* The user's text comes last, on its own line, so the instructions stay clear of it.
* The reply is never trusted: it goes through the same validation as Step 3, and any problem returns 502 with nothing saved.

**Breakdown prompt** (`LlmBreakdownStrategy`)

```
Break the following task into 2 to 6 concrete subtasks.
Reply with ONLY the subtasks, one per line, in exactly this format:
title|description
No numbering, no bullets, no blank lines, no other text. Do not use the | character inside a title.
Task title: <title>
Task description: <description>
```

* A fixed `title|description` line format can be parsed with plain `String` methods (`split`, `indexOf`), with no JSON needed.
* "2 to 6" keeps the list useful and bounded; "no numbering, no bullets" removes the usual clutter, and the parser still tolerates a leading `- ` and blank lines.
* Forbidding `|` inside a title keeps the separator unambiguous.
* Every item is validated before anything is saved; one bad item means none are saved (all-or-nothing) and a 502 is returned.

## 6. What the AI-generated tests missed, and what I changed

The assistant's first checklist and `TestRunner` covered the happy paths and the obvious validation failures (empty title, bad priority, unknown id). Reviewing it against the brief showed these gaps, which I added to `TestRunner` (110 cases now, all PASS with fakes and no internet):

* **Dates:** only `2026-02-30` was tested. I added leap-year edges (2024 and 2000 accepted; 2023 and 1900 rejected), 31-day-month errors, month 13 and the wrong format.
* **Blank vs missing:** whitespace-only values, `null` fields, a `null` request, and the wrong case in `"TRUE"` / `"low"`.
* **Idempotency:** the same key reused for a different operation; a failed request must not be stored (retry with fixed input works); a blank key behaves like no key; and the fake model must be called **once** for a repeated key (call counter), and again after a failed AI call.
* **Bad model output:** empty title, missing title, wrong types (a number, an object), prose instead of JSON, truncated JSON, a JSON array, an empty reply, an exception or timeout, plus a reply wrapped in a code fence (accepted).
* **Breakdown:** one bad item among good ones must save none; lines without `|`; blank or bullet lines; the same key for a different task.
* **Subtasks:** a subtask of a subtask, unknown parent, cascade delete, and breaking down a subtask.
* **Queries:** page beyond the last page (200 with an empty list), page 0, page size 0 and 101, a bad `dueBefore`, and tasks without a due date sorting last in both directions.
* **Events:** a failed create announces nothing, completing twice announces once, and deleting a parent announces DELETED for each subtask. A removed listener stops receiving events.

Changes this led to: the error details for a bad breakdown item name the item (`subtasks[1].title`); failures throw before the idempotency store is written, so only successes are stored; and the keyed section is `synchronized` so two simultaneous retries cannot both create a task.

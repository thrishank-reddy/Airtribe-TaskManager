# API Contract

Every operation is a method on `TaskApi` and returns an `ApiResponse` with an integer **status** and a JSON **body**. No operation ever throws to the caller.

## 1. Conventions

* Dates are strings in `YYYY-MM-DD` and must be real calendar dates (leap years respected; `2026-02-30` is rejected).
* `completed` in a request is the string `"true"` or `"false"`. In responses it is a JSON boolean.
* `priority` is one of `LOW`, `MEDIUM`, `HIGH` (exact upper case) or absent.
* `idempotencyKey` is optional (`null` or blank means "no key").
* IDs are positive integers assigned by the repository.

## 2. Task object (success body)

```
{
  "id": 1,
  "title": "Write report",
  "description": "Quarterly report",
  "completed": false,
  "dueDate": "2026-12-01",       // string or null
  "priority": "HIGH",            // string or null
  "parentId": null,              // integer for a subtask, otherwise null
  "recurrence": null             // string such as "monthly", or null
}
```

List responses use `{"items":[Task, ...]}`. `listTasks` adds `page`, `pageSize`, `totalItems` and `totalPages`.

## 3. Operations

| Operation | Input | Success | Errors |
|---|---|---|---|
| createTask | title, description, completed required; dueDate, priority optional; optional idempotency key | 201 Task | 400, 422, 500 |
| getTask | id | 200 Task | 404, 500 |
| listTasks | optional filters (status, priority, keyword, dueBefore), sort, page (default 1), pageSize (default 10, max 100) | 200 page object | 400, 500 |
| updateTask | id, full TaskRequest (replaces all fields) | 200 Task | 400, 404, 500 |
| completeTask | id | 200 Task (completed true; repeating it is harmless) | 404, 500 |
| deleteTask | id | 200 `{"deleted": id}`; also deletes the task's subtasks | 404, 500 |
| createTaskFromText | text (not blank), optional idempotency key | 201 Task | 400, 422, 502, 503, 500 |
| createSubtask | parentId, TaskRequest | 201 Task with parentId set | 400, 404, 500 |
| listSubtasks | parentId | 200 `{"items":[...]}` | 404, 500 |
| breakDownTask | id, optional idempotency key | 201 `{"items":[subtasks]}` | 400, 404, 422, 502, 503, 500 |

### Operation rules

* **createTaskFromText:** the text goes to the model; the reply becomes a TaskRequest and passes the same validation as createTask. Invalid model output, a model failure or a timeout gives 502 and saves nothing. A missing `LLM_API_KEY` gives 503.
* **createSubtask / breakDownTask:** a task that is itself a subtask cannot be given subtasks or be broken down (400). For breakDownTask every proposed item is validated first; if any item is invalid, or the model call fails, **none** are saved (502).
* **Idempotency (createTask, createTaskFromText, breakDownTask):** same key + same request returns the stored response and creates nothing (the parser is not called again); same key + different request returns 422. Only successful responses are stored, so a client can fix bad input and retry with the same key. A key belongs to one operation: reusing it for another operation counts as a different request.
* **listTasks:** filters combine with AND; the order of processing is filter, then sort, then paginate. A page beyond the last page returns 200 with an empty `items` list. Tasks with no dueDate (or priority) sort last.

## 4. Error response

Every error returned by `TaskApi` has exactly this shape. `code` and `message` are always strings; `details` is always an array (empty when there is nothing field-specific).

```
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Validation failed",
    "details": [ { "field": "title", "issue": "must not be empty" } ]
  }
}
```

## 5. Error codes

| code | status | meaning | details |
|---|---|---|---|
| VALIDATION_ERROR | 400 | invalid input: empty title or description, completed not "true"/"false", impossible dueDate, bad priority, bad page/pageSize, or a subtask asked to have subtasks / be broken down | one entry per problem (field + issue); several can be reported together |
| NOT_FOUND | 404 | no task with the given id (or parent id) | empty |
| IDEMPOTENCY_CONFLICT | 422 | the idempotency key was already used with a different request | empty |
| BAD_GATEWAY | 502 | the model call failed or timed out, or its output failed validation; nothing was saved | field issues when validation failed, otherwise empty |
| SERVICE_UNAVAILABLE | 503 | `LLM_API_KEY` is not set | empty |
| INTERNAL_ERROR | 500 | any unexpected exception; the message never leaks internals | empty |

## 6. Field rules (validation)

| field | rule | issue text |
|---|---|---|
| title | not null, not blank | must not be empty |
| description | not null, not blank | must not be empty |
| completed | exactly "true" or "false" | must be exactly "true" or "false" |
| dueDate | optional; real YYYY-MM-DD date | must be a real date in YYYY-MM-DD format |
| priority | optional; LOW, MEDIUM or HIGH | must be LOW, MEDIUM or HIGH |
| page | 1 or greater | must be 1 or greater |
| pageSize | 1 to 100 | must be between 1 and 100 |

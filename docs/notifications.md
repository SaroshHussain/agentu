# Notifications and settings (Z3)

This guide covers Z3: storing the events the team plan assigns to Zain, listing
them in the bell, and the two Profile and Settings switches that control the
scheduled sync and the twenty-four hour deadline reminder.

## What is real and what is mocked

Notification storage is real: rows are written to the H2 `notifications` table
by the M1 `Notification` entity and read back through the API. The events are
produced by the rest of the backend, which is still partly mocked for the course
demo: job sync reads the S0 Gmail fixtures, Classroom sync reads
`mock/classroom.json`, and the AI provider is the M1 mock unless a real profile
is active. Z3 therefore stores and lists honest demo events, not a live push
service. There is no Firebase or email delivery in this step; the bell is the
only consumer.

The settings rows are also real and per student. Before the first save there is
no `user_settings` row, and both switches read as **off**, so the scheduler does
no background work for a new student until they opt in.

## Endpoints

All routes need `Authorization: Bearer <accessToken>` from Z1. Every query is
scoped to the signed-in student.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/notifications` | Lists the bell messages, newest first |
| POST | `/api/notifications/{id}/read` | Marks one message read |
| GET | `/api/settings` | Returns `autoSyncEnabled` and `deadlineRemindersEnabled` |
| PUT | `/api/settings` | Replaces both switches |

`GET /api/notifications` and `GET`/`PUT /api/settings` are the routes in the
team plan. The mark-read route is an additive extension: the M1 `Notification`
entity already has a `readAt` column, and keeping unread state on the server
means the bell behaves the same after a reinstall. It is safe to ignore from a
client that only lists messages.

### Notification body

```json
{
  "id": "0c8d4c1e-6b6a-4f5e-9f6b-1f2a3b4c5d6e",
  "type": "DEADLINE_SOON",
  "subjectId": "9b0f0a52-0df5-4c4e-8a7d-2f6a1c3d5e7f",
  "message": "Deadline soon: Design Patterns Exercise. Due Mon, 21 Dec 2026 18:59 UTC.",
  "createdAt": "2026-12-13T09:00:00Z",
  "read": false
}
```

`type` is the `NotificationType` name from the shared M1 contract.
`subjectId` is the id of the row the message is about, so the bell can open the
matching job, assignment, notes, quiz or draft. `read` becomes `true` after the
mark-read route stores the first read time.

### Settings body

```json
{
  "autoSyncEnabled": true,
  "deadlineRemindersEnabled": true
}
```

Both fields are required. `PUT` replaces the whole object, and a missing field
is rejected with `400 VALIDATION_FAILED` instead of silently turning the switch
off.

### Example

```sh
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/exchange \
  -H 'Content-Type: application/json' \
  -d '{"serverAuthCode":"mock-google:student@example.test"}' | jq -r .accessToken)

curl -s -X PUT http://localhost:8080/api/settings \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"autoSyncEnabled":true,"deadlineRemindersEnabled":true}'

curl -s http://localhost:8080/api/notifications -H "Authorization: Bearer $TOKEN"
curl -s -X POST "http://localhost:8080/api/notifications/<id>/read" \
  -H "Authorization: Bearer $TOKEN"
```

## Events that become messages

Z3 listens only for the events the team plan gives to Zain. `NewMaterialEvent`
and `NewAssignmentEvent` are intentionally not in the bell; they belong to
Sarosh and Mudassar.

| Event | Stored type | Message example |
| --- | --- | --- |
| `NewJobEvent` | `NEW_JOB` | `New job: Summer Backend Internship at Northstar Systems (Lahore)` |
| `NotesReadyEvent` | `NOTES_READY` | `Notes ready: Design Patterns` |
| `QuizReadyEvent` | `QUIZ_READY` | `Quiz ready: Design Patterns Quiz` |
| `DraftReadyEvent` | `DRAFT_READY` | `Draft ready: Bell List Lab. Review it before you submit.` |
| `DeadlineSoonEvent` | `DEADLINE_SOON` | `Deadline soon: Bell List Lab. Due Sat, 13 Dec 2026 14:10 UTC.` |

The listener uses `@TransactionalEventListener(phase = AFTER_COMMIT,
fallbackExecution = true)`:

- **After commit** because `JobSyncService` publishes `NewJobEvent` before its
  transaction commits. Reading the job during the event would not find it, and
  a rolled-back sync must not leave a message behind.
- **Fallback execution** because `ClassroomMaintenance` publishes
  `DeadlineSoonEvent` after the reminder transaction has already committed, so
  there is no active transaction to wait for.
- **New transactions** in the listener's helpers and in
  `NotificationService.record`. During `afterCommit` the original transaction is
  still bound to the thread, so a default `REQUIRED` write would join a
  completed transaction and never be committed.

A listener failure is logged at `WARN`; it never rolls back the job sync, notes,
quiz or draft that produced the event. A missing or foreign `subjectId` is
logged and skipped, so one student's event can never create a row for another
student.

## Deduplication

The `notifications` table has a unique constraint on
`(user_id, type, subject_id)`, and `NotificationService.record` checks the same
triple first. Syncing Gmail twice already publishes no second `NewJobEvent`, and
the database constraint is the backstop if two listeners race. Re-publishing the
same event is therefore harmless.

## How the switches reach the scheduler

`DatabaseSettingsQuery` implements the shared `SettingsQuery` port that
`ClassroomMaintenance` already calls every thirty minutes:

1. With `autoSyncEnabled` on, `ClassroomSyncService.sync` imports the Classroom
   fixture for that student.
2. With `deadlineRemindersEnabled` on, `DeadlineReminders.recordUpcoming` claims
   pending assignments inside the next twenty-four hours and publishes one
   `DeadlineSoonEvent` per assignment.
3. With both off, the scheduler does nothing for that student.

Auto-sync therefore also lets the existing M4 automation queue a draft for each
newly imported assignment. With the `groq` profile active, that sends the
assignment text to Groq. Turning the switch off stops future scheduler runs; it
does not cancel a draft that was already queued or recall text already sent.

The reminder is claimed once per assignment by the existing
`deadline_reminder_records` table, so the scheduler does not repeat the same
message every half hour.

## Failures

| Case | Response |
| --- | --- |
| Missing or expired bearer | `401` / `INVALID_SESSION` |
| Unknown notification, or another student's notification | `404` / `NOTIFICATION_NOT_FOUND` |
| `{id}` is not a UUID | `400` / `VALIDATION_FAILED` |
| Missing settings field or malformed JSON | `400` / `VALIDATION_FAILED` |
| Missing account behind a valid bearer | `401` / `INVALID_SESSION` |

`NOTIFICATION_NOT_FOUND` is deliberately the same for "does not exist" and
"belongs to somebody else", so one student cannot probe another student's ids.

## Tests

- `NotificationFlowTest` starts the real HTTP server and covers bearer
  enforcement, one message per new job, repeat-sync deduplication, per-student
  isolation, mark-read (including the foreign-id 404), default settings,
  update and read-back, invalid bodies, settings isolation, and the plan's
  acceptance line: enabling the reminder and letting the real scheduler record
  it, then finding it in the bell.
- `NotificationEventsFlowTest` persists notes, quiz, draft and assignment rows,
  publishes the four non-job events, and checks the exact message text, the
  event deduplication, and the missing/foreign reference cases.

Run them with:

```sh
./mvnw -B test -Dtest='Notification*'
```

## Demo caveat

The reminders are in-app bell rows. They are not push notifications, and the
Android client still keeps a local read flag for its existing demo reminder.
Wiring the bell screen to `GET /api/notifications` and `POST
/api/notifications/{id}/read` is the remaining client step. Firebase delivery
would be a separate feature with its own credentials and was not part of Z3.

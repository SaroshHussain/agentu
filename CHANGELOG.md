# Changelog

All notable changes to the AgentU backend are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/).

## [Unreleased]

### Added

- Z3: `GET /api/notifications` returns the bell-list rows built from
  `NewJobEvent`, `NotesReadyEvent`, `QuizReadyEvent`, `DraftReadyEvent` and
  `DeadlineSoonEvent`, with the mark-read extension
  `POST /api/notifications/{id}/read`.
- Z3: after-commit listeners store one message per `(user, type, subject)` and
  resolve the text from the owning row, so another student's event cannot leak
  into the bell.
- Z3: `GET /api/settings` and `PUT /api/settings` store `autoSyncEnabled` and
  `deadlineRemindersEnabled` per student, with both switches off by default.
- Z3: `docs/notifications.md` walkthrough, including the acceptance demo where a
  due-soon reminder appears in the bell.
- Z2: `GmailAdapter` mock backed by the six S0 fixtures, with job extraction
  through `AIService` and a deterministic rule-based fallback for the mock
  provider. Non-job emails are left out.
- Z2: `GET /api/jobs` with the Android `type` and `q` filters,
  `GET /api/jobs/{id}`, and `POST /api/jobs/sync` reporting
  `X-Jobs-Scanned` and `X-Jobs-Created`.
- Z2: one `NewJobEvent` per newly stored job, per-user deduplication on the
  source message id, and `404 JOB_NOT_FOUND` for unknown or foreign job ids.
- Z2: `docs/job-discovery.md` walkthrough with the wire-to-column mapping.
- Z1: mock Google sign-in at `POST /api/auth/exchange` (alias `/api/auth/google`)
  that issues a short-lived AgentU bearer, with the mock clearly labelled and
  replaceable through the `GoogleIdentityVerifier` port.
- Z1: `GET /api/me` for the current user plus connection state, and
  `GET /api/auth/session` returning the exchange model for the Android
  `SESSION` key.
- Z1: `POST /api/auth/logout` and the Android `POST /api/signout` alias, which
  revoke the bearer immediately.
- Z1: connect, disconnect and list for Classroom, Gmail and Drive, scoped to the
  signed-in user and safe to repeat.
- Z1: shared `ApiError` envelope with a stable `code`, a safe `message` and a
  `requestId` that also appears in `X-Request-Id`; custom exceptions and one
  `@RestControllerAdvice`.
- Z1: bearer authentication interceptor that protects every `/api/**` route
  except sign-in and health, and rejects missing, unknown and expired tokens with
  the same 401.
- Z1: `docs/authentication.md` user guide and `docs/error-handling.md`.
- Z0: GitHub Actions workflow that builds and tests every push and pull request on Java 25 and
  uploads the JaCoCo report and executable JAR as artifacts.
- Z0: pull request template with the team ownership, test and secret-handling checklist.
- Z0: branch protection guide for `main` (one review, required `backend (Java 25)` check, merge commits only).

### Changed

- Z3: `PlaceholderSettingsQuery` is replaced by `DatabaseSettingsQuery`, which
  reads the M1 `UserSettings` entity; a student without a row reads as opted out.
  `UserSettings` gains an `update` method.
- Z3: the M1 `Notification` entity gains `markRead(Instant)` so the bell can keep
  the first read time. Both changes are additive to the shared package.
- Z2: `JobListing` gains a nullable `originalEmail` column so the details screen
  can show the source email, and `JobQuery.Listing` now carries `receivedAt` and
  `originalEmail`. `PlaceholderJobQuery` is replaced by the database-backed
  `JpaJobQuery`.
- Z2: `MockGmailAdapter` now serves the S0 fixture file (six emails) instead of a
  single hard-coded message.
- Z1: `PlaceholderCurrentUser` is replaced by `SessionCurrentUser`, which reads
  the validated bearer inside a request and keeps the shared sample profile
  outside a request so scheduled work still resolves a user.
- Z0: README documents the CI quality gate and how to read the coverage artifact.

### Fixed

- Z3: `Notification.message` now has room for the longest formatted text
  (1000 characters), so a valid 255-character title cannot fail the insert and
  lose a reminder. `longTitlesStillFitTheMessageColumn` covers the bound.

## [0.1.0] - M1 foundation

### Added

- Spring Boot 4.2 + H2 foundation with JPA entities for accounts, courses, assignments, materials,
  notes, quizzes, drafts, jobs, notifications and settings.
- Query interfaces and placeholder implementations for every owner, domain events, and mock adapters
  for Classroom, Drive, Gmail and the LLM.

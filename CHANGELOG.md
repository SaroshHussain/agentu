# Changelog

All notable changes to the AgentU backend are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/).

## [Unreleased]

### Added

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

- Z1: `PlaceholderCurrentUser` is replaced by `SessionCurrentUser`, which reads
  the validated bearer inside a request and keeps the shared sample profile
  outside a request so scheduled work still resolves a user.
- Z0: README documents the CI quality gate and how to read the coverage artifact.

## [0.1.0] - M1 foundation

### Added

- Spring Boot 4.2 + H2 foundation with JPA entities for accounts, courses, assignments, materials,
  notes, quizzes, drafts, jobs, notifications and settings.
- Query interfaces and placeholder implementations for every owner, domain events, and mock adapters
  for Classroom, Drive, Gmail and the LLM.

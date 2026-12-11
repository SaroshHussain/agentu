# Changelog

All notable changes to the AgentU backend are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/).

## [Unreleased]

### Added

- Z0: GitHub Actions workflow that builds and tests every push and pull request on Java 25 and
  uploads the JaCoCo report and executable JAR as artifacts.
- Z0: pull request template with the team ownership, test and secret-handling checklist.
- Z0: branch protection guide for `main` (one review, required `backend (Java 25)` check, merge commits only).

### Changed

- Z0: README documents the CI quality gate and how to read the coverage artifact.

## [0.1.0] - M1 foundation

### Added

- Spring Boot 4.2 + H2 foundation with JPA entities for accounts, courses, assignments, materials,
  notes, quizzes, drafts, jobs, notifications and settings.
- Query interfaces and placeholder implementations for every owner, domain events, and mock adapters
  for Classroom, Drive, Gmail and the LLM.

# AgentU backend

[![build](https://github.com/SaroshHussain/agentu/actions/workflows/build.yml/badge.svg)](https://github.com/SaroshHussain/agentu/actions/workflows/build.yml)

M1 provides the Spring Boot and H2 foundation for the separate mobile app.
Use JDK 25 on every development machine. The checked-in Maven Wrapper
downloads the pinned Maven distribution on the first run.

Run these commands from the repository root.

```sh
./mvnw clean verify
java -jar target/agentu-backend-0.1.0-SNAPSHOT.jar
```

Use `mvnw.cmd clean verify` on Windows. JaCoCo writes the coverage report to
`target/site/jacoco/index.html`. Running the JAR from the repository
root stores the local H2 database under `data/`. To change its location, set
`AGENTU_DB_PATH` to the database path without the `.mv.db` suffix.

## Connect the mobile client

The [AgentU Android repository](https://github.com/SaroshHussain/AgentU-Android)
contains the mobile source code. To read or run it locally, clone it alongside
this repository. Run this command from the backend repository root.

```sh
git clone https://github.com/SaroshHussain/AgentU-Android.git ../AgentU-Android
```

Configure the mobile project's API base URL for the device running it.

| Client | Backend base URL |
| --- | --- |
| Same computer | `http://localhost:8080` |
| Android emulator | `http://10.0.2.2:8080` |
| Physical device on the same network | `http://<development-computer-LAN-IP>:8080` |

Call `GET /api/health` to verify the connection. Expect HTTP 200 and
`{"status":"UP"}`. If Android blocks HTTP, allow it in the mobile project's
debug configuration.

## Continuous integration

Every push and pull request runs [`.github/workflows/build.yml`](.github/workflows/build.yml) on
Java 25. The job executes `./mvnw -B clean verify`, so a failing test fails the build, and a red
check blocks the pull request once branch protection is enabled. Each run also uploads two
artifacts:

- `jacoco-report` — the HTML coverage report (`index.html` inside the artifact)
- `agentu-backend-jar` — the executable Spring Boot JAR

The JaCoCo coverage check is deliberately advisory until feature freeze. The build starts failing
below 70% line coverage on core logic when the team turns on the gate, which is tracked in
[`CHANGELOG.md`](CHANGELOG.md).

See [`docs/branch-protection.md`](docs/branch-protection.md) for the GitHub settings that enforce
"no direct pushes to `main`", one approval, and merge commits only.

## Branch workflow

Never commit to `main`. Start from the latest `main`, name the branch after the team-plan step, and
open a pull request:

```sh
git checkout main && git pull origin main
git checkout -b feat/z1-auth-connections
./mvnw clean verify
git push -u origin feat/z1-auth-connections
```

Merge with a **merge commit**, not a squash, so the step history stays visible. After merging, post
what is now available in the group chat.

## Extend the foundation

- Inject query interfaces from the owner packages for cross-feature reads.
  Queries return records, and JPA entities live in `common.persistence`.
- The Classroom, Drive, Gmail, and LLM interfaces use the Adapter pattern.
  Replace the corresponding mock bean when its feature is ready.
- `common.event` holds the immutable Observer events. Publish via
  `ApplicationEventPublisher` and subscribe with `@EventListener`. Use an
  after-commit transactional listener when it needs newly persisted data.
- `AIService.run` returns sample text. `AIService.submit` returns a sample
  tracking ID. M2 supplies task persistence, background processing, retries,
  and the Factory and Strategy implementations.

# AgentU backend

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

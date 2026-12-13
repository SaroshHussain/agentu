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

The backend exposes `GET /api/dashboard` for the Android live snapshot. It
combines the signed-in student's jobs, courses, assignments, lecture materials,
and notes. New notes are automatically passed to the Drive adapter after
generation, and the scheduled auto-sync checks both Classroom and Gmail when
the student's auto-sync setting is enabled.
For Android, notes use `POST /api/notes`,
`GET /api/notes/generation?operationId=...`, and
`POST /api/notes/drive-retry`.

The `google-oauth` profile enables the Gmail, Classroom, and Drive APIs.
The default profile uses demo fixtures. Android requires an HTTPS backend URL.
See the [Android setup](../AgentU-Android/README.md#run-with-google-workspace).

## Sign in and manage connections (Z1)

Z1 adds mock Google sign-in, short-lived AgentU bearer sessions, the current
user, and the Classroom, Gmail and Drive connection switches. The mock sign-in
is honest demo behaviour, not a real Google check: the "Google code" is
`mock-google:<email>`.

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| POST | `/api/auth/exchange` | none | Android `AUTH_EXCHANGE`; returns a bearer session |
| POST | `/api/auth/google` | none | Same handler as the exchange route |
| GET | `/api/auth/session` | bearer | Android `SESSION`; same body as the exchange |
| GET | `/api/me` | bearer | Current user plus the three connection flags |
| POST | `/api/auth/logout` | bearer | Revokes the bearer, 204 |
| POST | `/api/signout` | bearer | Android `SIGN_OUT` alias for logout |
| POST | `/api/connections/{classroom\|gmail\|drive}` | bearer | Connects a service |
| DELETE | `/api/connections/{classroom\|gmail\|drive}` | bearer | Disconnects a service, 204 |
| GET | `/api/connections` | bearer | Lists all three services and their state |

The sign-in body is `{"serverAuthCode":"mock-google:student@example.test"}`.
Every protected route needs `Authorization: Bearer <accessToken>`. Connections
are stored per user, and connect and disconnect can be repeated safely.

```sh
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/exchange \
  -H 'Content-Type: application/json' \
  -d '{"serverAuthCode":"mock-google:student@example.test"}' | jq -r .accessToken)

curl -s http://localhost:8080/api/me -H "Authorization: Bearer $TOKEN"
curl -s -X POST http://localhost:8080/api/connections/gmail -H "Authorization: Bearer $TOKEN"
```

See [`docs/authentication.md`](docs/authentication.md) for the full walkthrough
and [`docs/error-handling.md`](docs/error-handling.md) for the error envelope.

Sessions live in memory and last eight hours by default
(`agentu.auth.session-ttl`). The Android app keeps its AgentU bearer encrypted
with Android Keystore and validates it on launch. Restarting the backend still
revokes every session, so users must sign in again after a backend restart.

### Classroom cache and local Redis

The dashboard caches each account's Classroom projection in Redis for four
hours. H2 remains the durable source of truth; if Redis is unavailable, the
backend serves the persisted H2 records and logs the cache outage. A successful
`POST /api/sync` invalidates that account's snapshot only after the database
transaction commits, and the next dashboard read repopulates it. Redis uses
AOF persistence and a named volume in the local setup.

Start the local Redis service from this repository with:

```sh
docker compose -f compose.redis.yaml up -d
docker compose -f compose.redis.yaml exec -T redis redis-cli ping
```

The default backend URL is `redis://localhost:6379`. Set `AGENTU_REDIS_URL` to
the Redis service URL when running the backend elsewhere.

### Use Google OAuth locally

From the backend root, copy `.env.example` to the ignored `.env` and fill in the
Web client ID, secret, and registered callback. Alternatively, put the downloaded
Web OAuth JSON at `credentials/client_secret_SpringBoot.json` and leave the Web
credentials out of `.env`. Keep both sources private. To choose another JSON path,
set `agentu.auth.google.credentials-file`.

```sh
SPRING_PROFILES_ACTIVE=google-oauth ./mvnw spring-boot:run
```

In PowerShell:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'google-oauth'
.\mvnw.cmd spring-boot:run
```

For deployment, inject `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, and
`GOOGLE_REDIRECT_URI` into the backend process. Injected values take precedence
over `.env`. `GOOGLE_AUTH_URI` and `GOOGLE_TOKEN_URI` are optional Google endpoint
overrides. `GOOGLE_ANDROID_CLIENT_ID` and `GOOGLE_PROJECT_ID` are local metadata.
Keep the Web client secret on the backend.

Open `http://localhost:8080/oauth2/authorization/google` to sign in from a browser.
The credential must list the exact callback URI used by the backend, such as
`http://localhost:8080/login/oauth2/code/google`. After sign-in the callback
returns the same AgentU bearer session as the Android API.

Android can send a one-time `serverAuthCode` or a Google `idToken` to
`POST /api/auth/exchange`. Configure Android to use the Web client ID and request
the `openid`, `email`, and `profile` scopes. The Android code exchange uses an
empty redirect URI by default. Override `agentu.auth.google.mobile-redirect-uri`
if the mobile client uses an explicit URI.

The Google profile stores its data in `./data/agentu-google.mv.db` by default,
so local Google users have a separate database from demo users.

Enable Gmail API, Google Classroom API, and Google Drive API in the Google
Cloud project for the OAuth client. Configure its consent screen and add your
Google account as a test user if the app is in testing. For browser sign-in,
the profile requests Gmail read access, student Classroom read access, Drive
file creation, and Drive read access for course attachments. Set
`AGENTU_GOOGLE_WORKSPACE_SCOPES` to a space-separated list to customize the
browser permissions. Each user must grant the scopes required for their
features.

Use the returned AgentU bearer with these endpoints.

| Endpoint | Live behavior |
| --- | --- |
| `POST /api/jobs/sync` | Scans up to 30 recent Gmail messages matching job-related terms and imports recognized listings |
| `POST /api/sync` | Imports active student courses, published coursework, submission states, and PDF, DOCX, and PPTX attachments |
| `POST /api/notes/drive-retry` | Saves an existing note as a text file in the user's Drive or returns its existing save |

Google access and refresh tokens are kept in backend memory per verified
account. Sign in again after a backend restart. Enable the `groq` profile alongside `google-oauth` to generate notes from
Classroom material with Groq. The backend accepts PDF, DOCX, PPTX, XLSX,
plain text, Markdown, and CSV, and can export Google Docs, Slides, and Sheets
when Drive read access is granted. Scanned PDFs without text, external
videos, and unsupported attachments cannot be summarized by this text pipeline.
New lecture materials are imported without starting note generation. Students
choose a supported item and select **Generate study notes**; the app then
groups notes by course and Classroom post and opens saved notes in Drive.

## Quizzes (M3)

New lecture notes generate a multiple-choice quiz automatically. An owner can
also generate a quiz for existing notes. Both paths reuse the same saved quiz.
Call these routes with an AgentU bearer token.

| Method | Path | Request or result |
| --- | --- | --- |
| POST | `/api/quizzes` | Send `{"notesId":"<uuid>"}` to generate or retrieve a quiz. |
| GET | `/api/quizzes?courseId=<uuid>` | List quizzes. The course filter is optional. |
| GET | `/api/quizzes/{id}` | Read the questions and answer options. |
| POST | `/api/quizzes/{id}/answers` | Send `{"answers":[{"questionId":"<uuid>","optionIndex":0}]}` with one selection per question. The result includes the score and per-question feedback. |

## Find jobs in Gmail (Z2)

Z2 imports job emails into the Jobs list. The default profile reads the S0
fixtures in `mock/emails.json`, so the demo is repeatable without OAuth credentials:
three of the six emails are jobs and three are ordinary student mail.

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| GET | `/api/jobs` | bearer | Lists jobs, newest email first |
| GET | `/api/jobs/{id}` | bearer | One job, including the original email |
| POST | `/api/jobs/sync` | bearer | Imports new job emails, 204 |

`GET /api/jobs` accepts the Android chip filters
`type=all|internship|fulltime|parttime|remote` and `q` to search the title,
company, location and skills. Sync is idempotent: the first call creates three
rows from the six fixtures, reports them in `X-Jobs-Created`, and later calls
create none. Each new row publishes `NewJobEvent` once, ready for Z3
notifications.

```sh
curl -i -X POST http://localhost:8080/api/jobs/sync -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8080/api/jobs?type=internship&q=sql" \
  -H "Authorization: Bearer $TOKEN"
```

See [`docs/job-discovery.md`](docs/job-discovery.md) for the field mapping,
deduplication rules and the mock-versus-real boundary.

## Notifications and settings (Z3)

Z3 stores the events the team plan assigns to Zain (`NewJobEvent`,
`NotesReadyEvent`, `QuizReadyEvent`, `DraftReadyEvent`, `DeadlineSoonEvent`) in
the bell and backs the two Profile and Settings switches with a real row per
student.

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| GET | `/api/notifications` | bearer | Lists the bell messages, newest first |
| POST | `/api/notifications/{id}/read` | bearer | Marks one message read |
| GET | `/api/settings` | bearer | Reads `autoSyncEnabled` and `deadlineRemindersEnabled` |
| PUT | `/api/settings` | bearer | Replaces both switches |

Both switches default to off. Turning `deadlineRemindersEnabled` on makes the
existing thirty-minute Classroom scheduler record one reminder per assignment
that enters the next twenty-four hours; the reminder then appears in
`GET /api/notifications`. Auto-sync imports assignments and lets the existing
M4 automation queue drafts for them; with the `groq` profile active, assignment
text is sent to Groq. Turning the switch off stops future scheduler runs, not
drafts already queued. A listener runs after the producing transaction
commits, so a repeated Gmail sync or an event redelivery cannot duplicate a
message. The mark-read route is an additive extension over the three routes in
the team plan.

```sh
curl -s -X PUT http://localhost:8080/api/settings -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"autoSyncEnabled":true,"deadlineRemindersEnabled":true}'
curl -s http://localhost:8080/api/notifications -H "Authorization: Bearer $TOKEN"
```

See [`docs/notifications.md`](docs/notifications.md) for the event-to-message
table, the after-commit rationale and the error cases.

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

## AI task progress (M2)

`AIService.run(type, input)` waits for a mock result for `NOTES`, `QUIZ`,
`SOLVE`, or `JOB_EXTRACT`. `AIService.submit(type, input)` queues work for
the current user and immediately returns the persisted task ID. Background
features with a known user can call `submit(userId, type, input)`.

Poll `GET /api/tasks/{id}` with the owner's AgentU bearer. The response includes
`id`, `type`, `status`, `progressPercent`, `attempts`, `result`, and `error`.
Poll while the status is `QUEUED` or `RUNNING`. A completed task is `DONE` with
100% progress and a result. A task that exhausts three attempts, including the
initial attempt, is `FAILED` with an error message. Task IDs owned by another
user return 404.

The single backend worker stores task state in H2. On restart it resumes
queued tasks and requeues interrupted work that has attempts remaining.

## Assignment solution drafts (M4)

Classroom sync queues a draft for each newly discovered assignment. The solver
uses the assignment instructions and any text supplied by the Classroom adapter
for attachments. It saves a draft with a step-by-step explanation for the
student to review.

| Method | Path | Result |
| --- | --- | --- |
| POST | `/api/assignments/{id}/draft` | Start a draft for an existing assignment or reuse its current task. Returns 202 with `taskId` while generation is pending, or 200 with `draftId` once saved. |
| GET | `/api/tasks/{id}` | Poll background status and progress. A new POST can retry a task that has exhausted its attempts. |
| GET | `/api/assignments/{id}/draft` | Read the saved draft. Returns 404 until the draft is available. |

The default profile uses the mock provider. To generate drafts with Groq, set
`GROQ_API_KEY` or `GROQ_API` in your environment or in the ignored root `.env`
file. In that file, use an unquoted `KEY=value` entry. Start the `groq`
profile from the repository root. The default model is `openai/gpt-oss-20b`.
Set `GROQ_MODEL` to select another chat model.

```sh
./mvnw spring-boot:run -Dspring-boot.run.profiles=groq
```

With that profile active, assignment instructions and attachment text are sent
to the Groq Chat Completions API. Other AI tasks continue to use the mock
provider except for lecture notes, which also use Groq. Set
`GROQ_API_KEY_FILE` to a mounted secret file when deploying in a container.
Set `AGENTU_AI_GROQ_ASSIGNMENT_DRAFTS=false` to use Groq for notes only.
Combine `groq` and `google-oauth` to import Classroom materials and save
notes to Drive.

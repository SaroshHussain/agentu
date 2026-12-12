# Job discovery from Gmail (Z2)

This guide covers Z2: reading job emails, extracting the fields the Jobs screen
shows, storing one row per email, and publishing `NewJobEvent` for new listings.

## What is real and what is mocked

Z2 does **not** call Gmail. `GmailAdapter` is the port; `MockGmailAdapter` reads
the six S0 fixtures from `src/main/resources/mock/emails.json`. Three of those
fixtures are job posts and three are ordinary student mail. A real Google
integration replaces only `MockGmailAdapter` and keeps the rest of the package.

Extraction asks the configured AI provider first (`AIService.run` with
`TaskType.JOB_EXTRACT`). A provider that answers with a JSON object takes
precedence. The M1 mock LLM answers with prose, so the deterministic
`RuleBasedJobExtractor` is the fallback that makes the demo predictable. That
fallback is honest demo behaviour, not a claim that an LLM read the email.

## Endpoints

All three routes need `Authorization: Bearer <accessToken>` from Z1. Every query
is scoped to the signed-in student.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/jobs` | Lists jobs, newest email first |
| GET | `/api/jobs?type=internship&q=sql` | Same list with the Jobs-screen filters |
| GET | `/api/jobs/{id}` | One job, including the original email |
| POST | `/api/jobs/sync` | Imports new job emails; 204 with two counts |

`type` accepts `all`, `internship`, `fulltime`, `parttime` and `remote`.
Comparison ignores case and punctuation, so `fulltime` matches `Full-time`.
`remote` also matches a location containing "Remote". `q` searches the title,
company, location and skills.

`POST /api/jobs/sync` returns `204 No Content` with:

| Header | Meaning |
| --- | --- |
| `X-Jobs-Scanned` | Emails returned by the Gmail adapter |
| `X-Jobs-Created` | Jobs stored by this call; `0` on a repeat sync |

### Example

```sh
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/exchange \
  -H 'Content-Type: application/json' \
  -d '{"serverAuthCode":"mock-google:student@example.test"}' | jq -r .accessToken)

curl -i -X POST http://localhost:8080/api/jobs/sync -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8080/api/jobs?type=internship" -H "Authorization: Bearer $TOKEN"
```

The first sync reports `X-Jobs-Scanned: 6` and `X-Jobs-Created: 3`. Calling it
again reports `X-Jobs-Created: 0` and the list stays at three rows.

## Wire mapping

The JSON names come from `docs/BACKEND_API_CONTRACT.md` in the Android
repository. The stored column names are the M1 entity names.

| JSON field | Stored value |
| --- | --- |
| `id` | `JobListing.id` |
| `title` | `JobListing.role` |
| `company` | `JobListing.company` |
| `location` | `JobListing.location`, nullable |
| `type` | `JobListing.employmentType`, nullable |
| `receivedAt` | `JobListing.receivedAt`, ISO-8601 instant |
| `summary` | `JobListing.requirements`, short AI or rule summary |
| `skills` | `JobListing.skills`, comma-separated |
| `originalEmail` | `JobListing.originalEmail`, subject and body |
| `applyUrl` | `JobListing.applyUrl`, HTTPS only |

## How an email becomes a job

1. `JobSyncService.sync` loads the message ids and skips any id already stored
   for that student.
2. `JobExtractionService` asks the provider, then reads the answer with
   `JobExtractionParser`. A valid job object wins; otherwise the rule extractor
   runs.
3. `RuleBasedJobExtractor` treats an email as a job only when it contains both a
   hiring word (apply, hiring, internship, trainee, ...) and an `https://` link.
   The subject must look like `<role> at <company>`; trailing words such as
   "opening" are removed from the role.
4. `JobListingRepository` saves the row, and `NewJobEvent(userId, jobId)` is
   published only for newly created jobs. Z3 uses that event to notify the
   student without re-notifying on every sync.

The unique constraint `(user_id, source_message_id)` on `job_listings` is the
database backstop against duplicates.

## Failures

| Case | Response |
| --- | --- |
| Missing or expired bearer | `401` / `INVALID_SESSION` |
| Unknown job id, or another student's job | `404` / `JOB_NOT_FOUND` |
| `{id}` is not a UUID | `400` / `VALIDATION_FAILED` |
| Provider error during sync | The rule extractor is used; the failure is logged at `WARN` |

`JOB_NOT_FOUND` is deliberately the same for "does not exist" and "belongs to
somebody else", so one student cannot probe another student's ids.

## Tests

- `JobSyncFlowTest` starts the real HTTP server and covers sync counts, the
  three job rows, the wire fields, repeat-sync deduplication, filters, search
  order, detail, user isolation, authentication and events.
- `JobExtractionTest` covers the rule extractor, the AI JSON parser, provider
  failure fallback and the filter normalisation without Spring.

Run both with:

```sh
./mvnw -B test -Dtest='Job*'
```

## Demo caveat

The mock Gmail fixtures are shared by every demo account, so each new student
sees the same six emails. That is intentional for the course demo and must be
replaced by a per-user Gmail call before this is presented as a live service.

# Error handling

Every AgentU API failure uses one JSON envelope so the Android client, the
on-device logs and the server logs agree on what happened. This note explains
the contract, the status codes, the logging rules, and how to add a new failure
without breaking the envelope.

## The envelope

```json
{
  "code": "INVALID_SESSION",
  "message": "The session is invalid or has expired",
  "requestId": "0d1f3c56-2e7b-4d0a-9a52-6ae2f0f4a8b1"
}
```

| Field | Meaning | Rules |
| --- | --- | --- |
| `code` | Stable machine value | Never changed once shipped; the client may branch on it |
| `message` | Human-readable sentence | Safe to show to a developer; never contains stack traces, SQL, tokens or secrets |
| `requestId` | Correlation id | Also returned in the `X-Request-Id` header and written to the log context (MDC) |

The Android client treats the HTTP status as authoritative and does not render
the raw body, but the envelope still keeps the server and client diagnosis
consistent.

## Implementation

- `ApiException` is the abstract base. Each concrete failure carries its own
  `HttpStatus` and stable `code`, for example `InvalidSessionException`
  (`401` / `INVALID_SESSION`) and `UnknownServiceException`
  (`400` / `UNKNOWN_SERVICE`).
- `ApiExceptionHandler` (`@RestControllerAdvice`) is the single place that turns
  those exceptions into the envelope. Domain code throws; it never builds an HTTP
  response.
- `RequestIdFilter` assigns the request id, sets `X-Request-Id`, and puts it in
  the logger MDC so a log line can be matched to a response.

Keep the following rule for new code:

- Throw a subclass of `ApiException` for expected problems.
- Do not catch an exception just to return a status; let the advice handle it.
- Do not add empty `catch` blocks. If recovery is genuinely possible, catch the
  narrow exception, log it at the right level, and explain the fallback in a
  comment. Otherwise let it propagate.
- Never put `e.getMessage()` from arbitrary low-level exceptions into the
  `message` field; that can leak driver, SQL or payload details. Log it instead.

## Status and code map

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_FAILED` | Missing, malformed or unreadable body; wrong parameter type; unsupported media type |
| 400 | `UNKNOWN_SERVICE` | Connection path names a service outside classroom, gmail, drive |
| 401 | `INVALID_GOOGLE_TOKEN` | Mock Google code is absent, too long, not the configured prefix, or not an email |
| 401 | `INVALID_SESSION` | Missing, malformed, unknown or expired bearer token |
| 404 | `NOT_FOUND` | No route matches the path |
| 405 | `METHOD_NOT_ALLOWED` | Route exists but the HTTP method is not supported |
| 500 | `INTERNAL_ERROR` | Unexpected failure; details are logged, not returned |

Future owners use the same map: 400 or 422 for invalid input, 401 for absent or
expired authentication, 403 for missing access, 404 for a missing resource,
409 for a conflicting operation, 429 for throttling, and 5xx for transient
server errors.

## Logging rules

| Situation | Level | Content |
| --- | --- | --- |
| Expected 4xx | WARNING | Method, path, code and status; no body and no token |
| Unexpected 5xx | ERROR | Full stack trace with the request id in the MDC |
| Successful sign-in and connection change | INFO | User id and service name; never the token |

Tokens are never logged. Request bodies are never logged at any level.

## Security notes

- Missing, unknown and expired tokens all return the same `INVALID_SESSION`
  response, so an attacker cannot tell whether a token ever existed.
- The per-service connection read is scoped to the authenticated user, and the
  account row is re-checked on every call.
- The 500 response is deliberately generic; the diagnosis lives in the server
  log, keyed by `requestId`.

## Testing

The error paths are covered by `AuthFlowTest` and `ConnectionFlowTest`:

- a malformed Google code returns `401 INVALID_GOOGLE_TOKEN`
- a missing sign-in field returns `400 VALIDATION_FAILED`
- a missing or revoked bearer returns `401 INVALID_SESSION`
- an unknown service returns `400 UNKNOWN_SERVICE`
- the `X-Request-Id` header and the `requestId` field are present

When you add a new failure, add a test that asserts the status and the `code`,
not the exact message, so messages stay editable.

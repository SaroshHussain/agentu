# Sign-in, sessions and connections

This guide covers the Z1 part of the backend: mock Google sign-in, the AgentU
bearer session, the current user, and the Classroom, Gmail and Drive connection
state. It is written for a reviewer who wants to try the endpoints by hand.

## What is real and what is mocked

Z1 does **not** call Google. The mobile client's "one-time Google code" is
replaced by `mock-google:<email>` so the flow can be demonstrated and tested
without OAuth credentials. The rest of the design is the production shape:

- `GoogleIdentityVerifier` is the only place that trusts a code. A real
  deployment swaps `MockGoogleIdentityVerifier` for Google ID-token
  verification and changes nothing else.
- The backend issues its own short-lived bearer. The Android app never stores a
  Google token.
- `GoogleAccount` links the Google subject to an AgentU `UserAccount`, so
  signing in twice with the same email returns the same user id.

The mock is labelled as a mock in the code, the README and the response flow. It
must not be presented as real authentication.

## Prerequisites

- JDK 25 (the build requires it)
- The backend running on `http://localhost:8080`

```sh
./mvnw clean verify
java -jar target/agentu-backend-0.1.0-SNAPSHOT.jar
```

On Windows use `mvnw.cmd`. The examples below use `curl` and `jq`; on Windows
PowerShell, `curl.exe` and `jq` behave the same.

## 1. Sign in

```sh
curl -s -X POST http://localhost:8080/api/auth/exchange \
  -H 'Content-Type: application/json' \
  -d '{"serverAuthCode":"mock-google:student@example.test"}'
```

Expect HTTP 200:

```json
{
  "accessToken": "agtu_...",
  "expiresAt": "2026-12-12T09:00:00Z",
  "userId": "8f0c...",
  "email": "student@example.test",
  "displayName": "Student"
}
```

`accessToken` is the AgentU bearer. `userId` is stable for the email, so a
second sign-in returns a new token but the same `userId`.

`POST /api/auth/google` is the same handler.

### Why the display name is derived

The client may send `displayName`. When it does not, the mock verifier builds a
readable name from the email local part (`student@example.test` becomes
`Student`) so the profile screen never shows a blank name.

## 2. Read the current user

```sh
TOKEN='<accessToken from step 1>'
curl -s http://localhost:8080/api/me -H "Authorization: Bearer $TOKEN"
```

```json
{
  "id": "8f0c...",
  "email": "student@example.test",
  "displayName": "Student",
  "connections": [
    {"service": "classroom", "connected": false, "accountEmail": null},
    {"service": "gmail", "connected": false, "accountEmail": null},
    {"service": "drive", "connected": false, "accountEmail": null}
  ]
}
```

`GET /api/auth/session` returns the same shape as the sign-in response. That is
the route the Android `SESSION` key should point at.

## 3. Connect and disconnect services

```sh
curl -s -X POST   http://localhost:8080/api/connections/gmail -H "Authorization: Bearer $TOKEN"
curl -s -X DELETE http://localhost:8080/api/connections/gmail -H "Authorization: Bearer $TOKEN"
curl -s           http://localhost:8080/api/connections       -H "Authorization: Bearer $TOKEN"
```

- The service name is case-insensitive (`CLASSROOM` works).
- Connecting an already-connected service changes nothing.
- Disconnecting an already-disconnected service still returns 204.
- An unknown service returns HTTP 400 with code `UNKNOWN_SERVICE`.
- Connections are scoped to the signed-in user; one account cannot read or
  change another account's state.

This step only stores the intent to use a service. It does not fetch Classroom
or Gmail data. Those adapters are owned by the classroom, job and notes
features.

## 4. Sign out

```sh
curl -s -X POST http://localhost:8080/api/auth/logout -H "Authorization: Bearer $TOKEN" -i
```

Expect HTTP 204. The token is revoked immediately; reusing it returns HTTP 401.
`POST /api/signout` is the Android `SIGN_OUT` alias.

## Session rules

| Rule | Value |
| --- | --- |
| Token shape | `agtu_` + 32 random bytes, URL-safe Base64 |
| Lifetime | 8 hours (`agentu.auth.session-ttl=PT8H`) |
| Storage | In memory; a restart revokes every session |
| Clock | Injected `Clock`, so tests can freeze time |
| Expiry behaviour | Expired tokens are removed on first lookup and return 401 |

## Adding real Google verification

1. Implement `GoogleIdentityVerifier` with Google's token verification for the
   approved server client id.
2. Replace `MockGoogleIdentityVerifier` with that bean.
3. Keep `AccountService`, `SessionService`, `SessionStore` and the controllers
   unchanged.
4. Remove `agentu.auth.mock-token-prefix` from configuration and update this
   guide.

## Troubleshooting

| Symptom | Cause | Fix |
| --- | --- | --- |
| 401 `INVALID_GOOGLE_TOKEN` | Code is not `mock-google:<valid email>` | Check the body and the email shape |
| 400 `VALIDATION_FAILED` | No `serverAuthCode` or `idToken` | Send at least one |
| 401 `INVALID_SESSION` after restart | Sessions are in memory | Sign in again |
| 400 `UNKNOWN_SERVICE` | Path is not classroom, gmail or drive | Fix the service name |

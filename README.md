# Claims Desk

A home insurance claims desk: a customer files a claim with photos and a repair quote, and a claims handler reviews it and decides. It is built in stages with Angular, Java and PostgreSQL, with Python, .NET and Kafka to follow. All data is made up.

| Stage | What it adds | State |
|---|---|---|
| 1. File and decide | Angular app, Spring Boot service, PostgreSQL | Built |
| 2. AI reading | Python service and Kafka: reads the evidence and suggests a decision, with its accuracy measured | Planned |
| 3. Policies and payouts | .NET service: cover limits and payout records | Planned |

![Handler reviewing a claim](docs/screenshots/review.png)

## Run it

You need Docker with Compose.

```bash
cp .env.example .env
docker compose up --build
```

Open <http://localhost:4200> and sign in as `amira` or `karim` (customers) or `hana` (claims handler). The password is `DEMO_PASSWORD` from your `.env`.

## How it works

```
Browser ── nginx ──┬── Angular app (static files)
                   └── /api ── claims service (Spring Boot) ──┬── PostgreSQL
                                                              └── uploaded files (volume)
```

A claim moves through these states, and only these moves are possible:

```
SUBMITTED ── IN_REVIEW ──┬── APPROVED
                 ▲  │    └── REJECTED
                 │  ▼
              NEEDS_INFO
```

## Decisions worth a look

- **One place for the rules.** Every status change goes through [`ClaimStatus`](claims-service/src/main/java/dev/claimsdesk/claims/claim/ClaimStatus.java), and each one is written to an audit trail.
- **Two handlers, one claim.** A version column makes the second decision fail with 409 instead of overwriting the first.
- **Uploads are not trusted.** The type is read from the file's bytes, names are never used as paths, downloads are sent as attachments, and one bad file means nothing is saved.
- **Other people's claims look missing.** A customer asking for someone else's claim gets 404, not 403.
- **Session cookie, not tokens in the browser.** An HTTP-only session cookie with CSRF protection, on a single origin.

## Tests

| What | Command |
|---|---|
| Service, against a real PostgreSQL in a container | `cd claims-service && ./mvnw verify` |
| Web app | `cd web && npm ci && npm test -- --watch=false` |
| Browser, against the running stack | `cd e2e && npm ci && npx playwright install chromium && npx playwright test` |

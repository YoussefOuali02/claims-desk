# Claims Desk

A home insurance claims desk: a customer files a claim with photos and a repair quote, and a claims handler reviews it and decides. It is built in stages with Angular, Java, Python, .NET, Kafka and PostgreSQL. An AI service reads the evidence and suggests a decision; the handler decides how much to approve, and a .NET service works out what that pays. All data is made up.

## Demo

A walkthrough with voice-over, about four minutes: a customer files two claims, the AI reads the evidence, a handler decides, and the payout is recorded. It was recorded on made-up data.

https://github.com/user-attachments/assets/8747acd2-3973-42e8-9459-b77c787db112

## What is in it

| Stage | What it adds | State |
|---|---|---|
| 1. File and decide | Angular app, Spring Boot service, PostgreSQL | Built |
| 2. AI reading | Python service and Kafka: reads the evidence and suggests a decision, with its accuracy measured | Built, accuracy measured on Gemini |
| 3. Policies and payouts | .NET service: policies, excess and cover limit, one payout record for each approved claim | Built |

![Handler reviewing a claim](docs/screenshots/review.png)

![A customer's paid claim](docs/screenshots/paid.png)

## Run it

You need Docker with Compose.

```bash
cp .env.example .env
docker compose up --build
```

Open <http://localhost:4200> and sign in as `amira` or `karim` (customers) or `hana` (claims handler). The password is `DEMO_PASSWORD` from your `.env`; it is used when the demo accounts are first created, so changing it later has no effect on a database that already has them (`docker compose down -v` starts afresh and deletes all claims). If you have a `.env` from an earlier stage, add the new lines of `.env.example` to it.

### AI reading

The app runs without an API key; the handler then sees "AI reading is off". Three ways to see it work:

| In `.env` | What happens |
|---|---|
| `AI_MODE=fake` | Sample readings, clearly labelled, made by code. No key, no cost. |
| `GEMINI_API_KEY=...` and `AI_MODE=` empty | Gemini reads the files and judges the claim. Free on a [Google AI Studio](https://aistudio.google.com/apikey) project without billing, within its limits. |
| `ANTHROPIC_API_KEY=...` and `AI_MODE=` empty | Claude reads the files and judges the claim. Each call is paid for. Used first when both keys are set. |

Restart with `docker compose up -d` after a change. With a key, the files and description of a claim are sent to Google's or Anthropic's API, so use made-up data only. On Gemini's free tier Google [may use what is sent to improve its products, and people may review it](https://ai.google.dev/gemini-api/terms); its terms also require the paid tier for an app offered to users in the EEA, Switzerland or the UK. The default Claude model, Claude Opus 5.6, needs 30-day data retention: an organization set to zero data retention gets an error. `AI_MODEL` chooses another model (the defaults are `gemini-3.5-flash-lite`, which answered in seconds on the free tier on 2026-12-27, when `gemini-3.8-flash` often timed out, and `claude-opus-5-6`; the Gemini reader needs a Gemini 3 model). Claims filed earlier are read when the handler presses "Read this claim" or "Read again".

### How accurate is it?

On the 10 held-back claims, `gemini-3.5-flash-lite` on the free tier, run once on 2026-12-27:

| Measure | Result |
|---|---|
| Verdict | 10 of 10 |
| Policy clause | 10 of 10 |
| Facts read from the files (kind, damage type, total, currency, date) | 45 of 45 |
| Mismatches caught | 5 of 5 |
| False alarms | 0 |
| Claims that could not be read | 0 |
| Time per claim | 13.4 s |

Read it for what it is. Ten claims is a small sample, one run of a model that can answer differently next time, and the claims are made up and clear-cut: real ones are messier. It shows that the reading works on this policy, not how it would do in an insurer's office. Claude has not been measured.

There are [30 made-up claims with their expected answers](ai-service/eval/CLAIMS.md): 20 for improving the prompts and 10 held back, with photos of their own, for the score. The measurement covers verdicts, policy clauses, each fact read from the files, mismatches caught, false alarms, time and cost. The photos are [credited here](ai-service/eval/ATTRIBUTION.md).

With the AI service's Python environment set up (see Tests) and `ANTHROPIC_API_KEY` set in your shell, run this while improving the prompts (about 50 paid calls):

```bash
cd ai-service && .venv/bin/python -m claimsai.eval --split tune --yes
```

and then, once the prompts are settled, this for the score (about 27 paid calls). Only this result counts:

```bash
cd ai-service && .venv/bin/python -m claimsai.eval --split held-out --yes
```

To score Gemini instead, set `GEMINI_API_KEY` in your shell and add `--model gemini-3.5-flash-lite` to either command. The free tier limits calls per day: on 2026-12-27 it allowed 500 on `gemini-3.5-flash-lite` and 20 on `gemini-3.8-flash`, so a full run fits only the first.

## How it works

```
Browser ── nginx ──┬── Angular app (static files)
                   └── /api ── claims service (Spring Boot) ── PostgreSQL (schema "claims"), uploaded files
                                   │                 │
                                   │ Kafka           │ HTTP: policies, payout preview
                                   │                 │ Kafka: claim.approved ▶  ◀ payout.recorded
                                   ▼                 ▼
                    AI service (Python)        policy service (.NET) ── PostgreSQL (schema "policies")
                      ├── PostgreSQL (schema "ai")
                      └── Claude API or Gemini API
```

When a claim is filed or answered:

1. The claims service saves the claim and an outbox row in one transaction. A relay publishes the row to Kafka.
2. The AI service downloads the files over an internal address that needs a shared token and is not reachable through nginx.
3. One model call per file returns fixed fields: kind of file, damage, quote total, currency and date.
4. Code compares them: amount above the quotes, quote older than the incident, missing quote or photo, late report.
5. A second call gets those facts, never the files, and the [policy](ai-service/src/claimsai/policy.md). It suggests approve, reject or ask for more, with the clause.

When a claim is approved:

1. The handler types the amount to approve, at most what was claimed. The screen shows what it would pay, asked from the policy service over HTTP.
2. The claims service saves the approval and an outbox row for `claim.approved` in one transaction.
3. The policy service records one payout: the approved amount less the policy's excess, never below zero and never above the cover limit. Then it publishes `payout.recorded`.
4. The claims service marks the claim paid. No money moves: it is a record.

The demo policies are HOME-1001 (`amira`: excess €150, cover up to €10,000) and HOME-1002 (`karim`: €300 and €50,000).

A claim moves through these states, and only these moves are possible:

```
SUBMITTED ── IN_REVIEW ──┬── APPROVED ── PAID
                 ▲  │    └── REJECTED
                 │  ▼
              NEEDS_INFO
```

## Decisions worth a look

- **One place for the rules.** Every status change goes through [`ClaimStatus`](claims-service/src/main/java/dev/claimsdesk/claims/claim/ClaimStatus.java), and each one is written to an audit trail.
- **Two handlers, one claim.** A version column makes the second decision fail with 409 instead of overwriting the first.
- **Uploads are not trusted.** The type is read from the file's bytes, names are never used as paths, downloads are sent as attachments, and one bad file means nothing is saved.
- **Other people's claims look missing.** A customer asking for someone else's claim gets 404, not 403.
- **A claim and its message are saved together.** The outbox means filing works while Kafka is down, and nothing is lost.
- **Delivered twice, paid once.** Each request has an id; the AI service stores its answer and sends the same one again. Facts read from a file are reused.
- **The model only advises.** It has no way to change a claim, and the AI service's database login cannot read the claims schema.
- **Uploaded text is evidence, not instructions.** File names are not sent with the file, and the judging call sees extracted fields, not the files. This lowers the risk; it does not remove it.
- **One place for the money rule.** The sum is [one function](policy-service/src/PolicyService/Domain/Payout.cs); the preview and the record both use it.
- **Approved twice, paid once.** A claim can have only one payout row. An approval counts as handled only after the reply is on Kafka, so a stop at any point repeats the same answer.
- **A bad message does not block the queue.** One that cannot be read or stored goes to `claim.approved.dead`; a database or Kafka outage is retried until it ends.
- **The policy service can be down.** New claims are refused with "try again later" and nothing is half saved. Approving still works, and the payout follows.
- **Session cookie, not tokens in the browser.** An HTTP-only session cookie with CSRF protection, on a single origin.

## Tests

| What | Command |
|---|---|
| Service, against a real PostgreSQL in a container | `cd claims-service && ./mvnw verify` |
| Web app | `cd web && npm ci && npm test -- --watch=false` |
| Policy service, against real Kafka and PostgreSQL (.NET 11 SDK) | `cd policy-service && dotnet test` |
| AI service, against real Kafka and PostgreSQL, no key needed | `cd ai-service && python3 -m venv .venv && .venv/bin/pip install -e '.[dev]' && .venv/bin/pytest` |
| Browser, against the running stack | `cd e2e && npm ci && npx playwright install chromium && AI_MODE=fake npx playwright test`, with the stack started with `AI_MODE=fake` |

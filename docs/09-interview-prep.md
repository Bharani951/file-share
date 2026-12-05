# 09 · Interview prep: explain it, defend it, scale it

**Goal:** you can present this project in 30 seconds and in 3 minutes, answer the "why" questions
interviewers actually ask, design it for 1 million users, and talk honestly about its weaknesses.

> **Do this doc last.** Every answer here depends on docs 01–08. If an answer feels like memorising, go back to the doc it came from.

---

## 1. The 30-second pitch (rewrite it in your own words)

> "I built a file-sharing backend, like a small WeTransfer, in Java 21 with Spring Boot and MongoDB.
> You upload a file and get a link that expires after a time or a number of downloads, plus a secret code to delete it early.
> The interesting parts were concurrency (making sure a 5-download link allows exactly 5 downloads even when
> people click at the same moment, using atomic conditional updates), security (checking a file's real content,
> not its name, and storing only a hash of the delete code), and failure handling (rolling back half-finished
> uploads and cleaning up leftovers after a crash)."

## 2. The 3-minute walkthrough (structure)

Use this order. It shows you think like an engineer, not just a coder.

1. **Problem** (15 s): what the app does, the 4 endpoints.
2. **Architecture** (30 s): controller → service → MongoDB; bytes in GridFS, link details in `shares`. Draw it.
3. **One hard problem, in depth** (60 s): the last-download race. Draw the timeline with two users. Then show `findAndModify`. ([06](06-concurrency.md))
4. **One failure case** (30 s): a crash mid-upload → orphan → cleanup repairs it. Why the link is written last. ([07](07-reliability.md))
5. **One security decision** (20 s): magic bytes vs file names, or hash vs plain delete code. ([05](05-security.md))
6. **What I'd improve** (25 s): S3, rate limiting, tests, reconciliation job. (Section 5 below)

**Practise out loud**, with a timer. Record yourself once. It feels awkward, and it works.

---

## 3. Questions interviewers ask (try first, then open)

### About choices

<details>
<summary><b>Why MongoDB and not PostgreSQL?</b></summary>

Each link is one self-contained document with no relations, so no joins are needed. MongoDB gives atomic conditional updates
on a single document, which is exactly what download limits and the quota need. It also has TTL indexes for automatic cleanup
and GridFS for files. PostgreSQL would work just as well: the same logic is `UPDATE … WHERE … RETURNING`. If the app grew
users, teams and permissions (relational data), I'd lean towards PostgreSQL.
</details>

<details>
<summary><b>Why GridFS? Is that what you'd use in production?</b></summary>

GridFS keeps everything in one system, which is simple for a project, and it streams files in chunks so memory stays low.
In production I'd store the bytes in object storage (S3/GCS/R2) and keep only the details in the database. Object storage is cheaper,
scales almost without limit, and can serve downloads directly through pre-signed URLs or a CDN.
</details>

<details>
<summary><b>Why does the service throw exceptions instead of returning status codes?</b></summary>

The service holds business rules and shouldn't know about HTTP. It throws meaningful exceptions (`ShareGoneException`), and one
`@RestControllerAdvice` maps each to a status code. The rules can be reused outside HTTP, and all error formatting lives in one place.
</details>

### About concurrency

<details>
<summary><b>Two people click the last download at the same moment. What happens?</b></summary>

Exactly one gets the file. The download is counted with one `findAndModify` whose query requires `status = ACTIVE`,
`expiresAt > now` and `downloadCount < max`, and whose update is `$inc downloadCount`. MongoDB applies single-document updates
atomically, so the second request's condition no longer matches. It gets `null` and the user gets 410.
</details>

<details>
<summary><b>Why not use <code>synchronized</code>?</b></summary>

It only works inside one JVM. With two backend instances, each has its own lock and the race returns. It would also make
all downloads of all files wait in one line. Atomicity in the database works across instances and per document.
</details>

<details>
<summary><b>How do you enforce the 400 MB total limit safely?</b></summary>

One counter document. Uploads reserve space with a conditional `$inc`: "add my size only if `usedBytes <= limit − size`".
Reservation happens **before** storing the bytes, and failures release it. Adding up file sizes and comparing would be a check-then-act race.
</details>

### About failures

<details>
<summary><b>The server crashes in the middle of an upload. What's left behind?</b></summary>

If it crashes after storing the bytes but before inserting the link, there are bytes nobody points to (an orphan) and reserved space.
The cleanup job deletes GridFS files older than 1 hour that no link references and releases their space. The age limit protects uploads
in progress. The link is always written last, so a link never points to missing bytes.
</details>

<details>
<summary><b>What if the cleanup job stops running?</b></summary>

Users still see correct behaviour: download and info check expiry and limits themselves. Only disk space stops being freed.
Correctness doesn't depend on the timer.
</details>

### About security

<details>
<summary><b>Why store a hash of the delete code? Why SHA-256 and not bcrypt?</b></summary>

So a database leak doesn't let anyone delete files. Bcrypt is for weak, human-chosen passwords where each guess must be slow.
The delete code is 12 random characters from a 31-character alphabet (about 59 bits), so guessing is hopeless even with a fast hash.
</details>

<details>
<summary><b>How do you stop someone uploading malware named <code>cv.pdf</code>?</b></summary>

An extension allowlist, then Apache Tika reads the magic bytes and the real type must match the extension. Office files are ZIPs,
so the code checks for the required internal parts and rejects macros. Downloads are sent as attachments with `nosniff` and a sandbox CSP.
It still doesn't scan for viruses. I'd add ClamAV for that.
</details>

<details>
<summary><b>Does your CORS config protect the API?</b></summary>

No. CORS is a browser rule that stops other websites' JavaScript from reading my API's responses in a visitor's browser. Postman and scripts
ignore it. The real protection is the server-side checks and, ideally, rate limiting.
</details>

### About testing

<details>
<summary><b>How do you test a 7-day expiry?</b></summary>

Every class gets the time from an injected `Clock`. Tests provide a mutable clock and move it forward, so a 7-day expiry is tested in milliseconds.
Tests run against a real MongoDB through Testcontainers, so atomic operations and indexes behave like production.
*(Be honest: say which tests you've actually written. Right now most test files are empty. Write them before interviews. See [08](08-testing-with-postman.md#8-automated-tests).)*
</details>

---

## 4. System design: "How would this work for 1 million users?"

Interviewers love this follow-up. Don't jump to tools. Walk through **what breaks first**, then fix each thing.

### What breaks first

| Part | Problem at scale |
|---|---|
| File bytes in MongoDB (GridFS) | Huge storage cost, the DB becomes slow and hard to back up; every download goes through the backend |
| One backend instance | One machine's CPU, memory and network limit everything; if it dies, the site is down |
| Single MongoDB | No failover; one machine's disk and memory |
| Global 400 MB quota | Meaningless for many users |
| No rate limiting | Easy to abuse |
| Cleanup inside every instance | Duplicated work across instances |

### The improved design

```
                 ┌───────────────────────────────┐
  Browser ──────▶│ CDN / load balancer           │  TLS, rate limiting per IP
                 └──────────────┬────────────────┘
                                ▼
                 ┌───────────────────────────────┐
                 │ Backend × N (stateless)       │  any instance can serve any request
                 └───┬───────────────────────┬───┘
                     │                       │  1. "I want to upload" → backend returns a pre-signed URL
                     ▼                       │  2. browser uploads DIRECTLY to S3 (backend never touches bytes)
  ┌───────────────────────────┐              ▼
  │ MongoDB replica set       │   ┌──────────────────────┐      ┌──────────────────────────┐
  │ (or PostgreSQL)           │   │ Object storage (S3)  │─────▶│ Virus scan worker        │
  │ link details, counters    │   │ lifecycle rules      │event │ (ClamAV), marks "clean"  │
  └───────────────────────────┘   │ delete old objects   │      └──────────────────────────┘
                                  └──────────────────────┘
  ┌───────────────────────────┐
  │ One cleanup worker        │  (or ShedLock so only one instance runs it)
  └───────────────────────────┘
```

| Change | Why |
|---|---|
| **Bytes in S3 with pre-signed URLs** | The browser uploads and downloads directly to S3. The backend only handles small JSON. Cheaper and scales almost without limit. |
| **Download counting stays in the backend** | The backend does the same atomic `findAndModify`, **then** returns a short-lived (e.g. 60 s) pre-signed download URL. The limit stays correct. |
| **Stateless backend × N** | No per-user data kept in memory, so you can add instances behind a load balancer. (This backend is already stateless.) |
| **MongoDB replica set** | Automatic failover. Also makes multi-document transactions possible. Shard by `code` only if one replica set isn't enough. |
| **Per-user accounts + quotas** | A global quota doesn't make sense with many users. |
| **Rate limiting** | Per IP or per user, at the gateway, or with Redis-backed counters. |
| **Virus scanning** | Files stay "pending" until a worker scans them. |
| **S3 lifecycle rules + one cleanup worker** | Storage deletes expired objects by itself; one worker updates statuses. |
| **Observability** | Spring Boot Actuator + metrics (Micrometer → Prometheus/Grafana), structured logs, alerts on error rates. |

**The key insight to say out loud:** *"The atomic conditional update is the part that doesn't change. It works the same with 1 backend or 50,
because the database enforces it, not the JVM."*

---

## 5. Weaknesses and improvements (say these before they find them)

| Weakness | Fix | Doc |
|---|---|---|
| Most test files are empty | Write unit + integration tests (with `MutableClock` and Testcontainers) | [08](08-testing-with-postman.md) |
| Backend Dockerfile empty | Multi-stage Dockerfile (Maven build stage → small JRE runtime stage) | [01](01-tech-stack.md) |
| No rate limiting | Bucket4j, or at the gateway | [05](05-security.md) |
| No virus scanning | ClamAV worker | [05](05-security.md) |
| Quota can drift after some crashes | Hourly reconciliation job | [07](07-reliability.md) |
| Delete during download can break the download | Defer byte deletion to cleanup | [07](07-reliability.md) |
| Cleanup runs on every instance | ShedLock or a single worker | [07](07-reliability.md) |
| GridFS for bytes | S3 / MinIO | section 4 |
| No health endpoint for orchestration | Spring Boot Actuator `/actuator/health` | — |

Each of these is a small project. **Building 2–3 of them yourself** (tests, Dockerfile, rate limiting) is worth more than starting a new project.

---

## 6. Being honest about using AI

If asked "did you use AI?", don't hide it, and don't stop there:

> "Yes, I used AI to help write parts of it. Then I went through every part until I could explain it, tested the edge cases
> myself, and found and fixed things. For example, I tested the download limit with 20 parallel requests and broke the code on
> purpose to see the race condition happen."

That's the profile companies want: **uses AI well, and understands the result.** But it's only true if you've actually done docs 01–08.

---

## 7. Final self-test

Ask Claude (or a friend) to run a mock interview:

> "You are a senior backend interviewer. Interview me about my file-share project (Spring Boot + MongoDB) for 20 minutes.
> Ask follow-up questions on my weakest answers. At the end, tell me the 3 topics I should study more."

When you can do that comfortably, write the project's [README.md](../README.md) **yourself**: what it does, how to run it,
the design decisions, and the known limits. If you can write it without looking at these docs, you understand the project.

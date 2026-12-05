# 01 · The tech stack: what, why, and the alternatives

**Goal of this doc:** for every tool in this project, you can say **what it is**, **what job it does here**,
**why it was chosen**, and **what else could have been used**. Interviewers always ask "why X?".
"Because it's easy" or "because I know it" is true but weak. This doc gives you stronger answers.

---

## 1. The whole picture in one diagram

```
 ┌───────────────┐   HTTP (JSON + files)   ┌──────────────────────────────┐   MongoDB driver   ┌─────────────────────┐
 │ Browser /     │ ──────────────────────▶ │ Backend                      │ ─────────────────▶ │ MongoDB 8.2         │
 │ Postman       │ ◀────────────────────── │ Java 21 + Spring Boot 4      │ ◀───────────────── │ - "shares" docs     │
 └───────────────┘                         │ - Apache Tika checks files   │                    │ - GridFS file bytes │
                                           │ - built with Maven           │                    │ - "storage" counter │
                                           └──────────────────────────────┘                    └─────────────────────┘
                                                        port 8080                                  port 27017
                                                                                                  runs in Docker
```

| Layer | Tool | Version | Where you see it |
|---|---|---|---|
| Language | Java | 21 | [pom.xml](../backend/pom.xml) `<java.version>21` |
| Framework | Spring Boot | 4.1.2 | [pom.xml](../backend/pom.xml) `<parent>` |
| Build tool | Maven (+ wrapper `mvnw`) | — | [pom.xml](../backend/pom.xml), [mvnw.cmd](../backend/mvnw.cmd) |
| Database | MongoDB | 8.2 | [compose.yaml](../compose.yaml) `image: mongo:8.2` |
| DB access | Spring Data MongoDB | (from Boot) | `ShareRepository`, `MongoTemplate`, `GridFsTemplate` |
| File storage | GridFS (part of MongoDB) | — | [ShareService.java](../backend/src/main/java/com/example/fileshare/share/ShareService.java) |
| File type detection | Apache Tika (tika-core) | 3.3.2 | [FileTypeChecker.java](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java) |
| Containers | Docker + Docker Compose | — | [compose.yaml](../compose.yaml) |
| Tests | JUnit 5 + Testcontainers | — | [backend/src/test](../backend/src/test/java/com/example/fileshare) |
| Manual API testing | Postman / curl | — | [08-testing-with-postman.md](08-testing-with-postman.md) |
| Frontend (planned) | Vite build served by nginx | — | [compose.yaml](../compose.yaml) `frontend:` (folder not created yet) |

---

## 2. Java 21

**What it is:** a programming language. Your code is compiled to *bytecode* and run by the JVM
(Java Virtual Machine). Java 21 is an **LTS** (Long-Term Support) version, so companies use it for years.

**Modern Java features this project uses** (look for them in the code):

| Feature | Since | Example in this project |
|---|---|---|
| `record`: a short way to write a class that only holds data | Java 16 | [AppProperties.java](../backend/src/main/java/com/example/fileshare/config/AppProperties.java), [UploadResponse.java](../backend/src/main/java/com/example/fileshare/share/dto/UploadResponse.java), `ShareService.Uploaded` |
| Switch expressions (`case "1" -> 1;`) | Java 14 | [DownloadLimit.java](../backend/src/main/java/com/example/fileshare/share/DownloadLimit.java), `FileTypeChecker.describe` |
| `enum` with fields | old | [ExpiryOption.java](../backend/src/main/java/com/example/fileshare/share/ExpiryOption.java) |
| `try (...)` try-with-resources: auto-closes streams | Java 7 | `ShareService.upload`, line 94 |
| `InputStream.transferTo` | Java 9 | `ShareController.download`, line 72 |
| `java.time` (`Instant`, `Duration`, `Clock`) | Java 8 | everywhere |

**Why Java here:** you already know it, and it is one of the most used languages for backend jobs,
especially in banks, big product companies and enterprise software. Its strong typing catches many mistakes before the code runs.

**Alternatives:** Kotlin (also on the JVM, works with Spring), Go, Node.js (JavaScript/TypeScript), Python, C#.

**Study:** OOP (classes, interfaces), collections (`List`, `Map`, `Set`), exceptions,
`record`, streams and lambdas, `java.time`. If any of the features in the table above look strange, study them first.

---

## 3. Spring Boot 4

**What it is:** a framework, a big set of ready-made code that handles the boring parts of a backend:
- starting a web server (an embedded **Tomcat**, so you don't install a server yourself)
- turning HTTP requests into Java method calls, and Java objects into JSON
- connecting to MongoDB
- creating your objects and connecting them together (**dependency injection**, explained in [02](02-spring-boot-basics.md))
- reading settings from `application.properties`
- running scheduled jobs (`@Scheduled`)

Without Spring Boot, you would write hundreds of lines just to accept one HTTP request.

**Spring vs. Spring Boot:** *Spring* is the core framework. *Spring Boot* adds **auto-configuration**:
it sees `spring-boot-starter-data-mongodb` in your `pom.xml` and sets up the MongoDB connection for you.

**Watch out:** Spring Boot 4 is new (late 2025). Most tutorials online show Spring Boot 3.
Some names changed. Your own [application.properties](../backend/src/main/resources/application.properties) line 4 has a comment about exactly this
(`spring.mongodb.uri`, not the old `spring.data.mongodb.uri`). The web starter is `spring-boot-starter-webmvc`.

**Why Spring Boot here:** it's the standard Java backend framework. Most Java backend job descriptions list it.

**Alternatives:** Quarkus, Micronaut (other Java frameworks); Express/NestJS (Node), Django/FastAPI (Python), ASP.NET (C#).

**Study:** [02-spring-boot-basics.md](02-spring-boot-basics.md) covers what this project uses.

---

## 4. Maven and the Maven wrapper

**What it is:** a build tool. It
1. downloads the libraries listed in [pom.xml](../backend/pom.xml) (`<dependencies>`),
2. compiles your code,
3. runs tests,
4. packages everything into one runnable `.jar` file.

**The wrapper (`mvnw`, `mvnw.cmd`):** a small script that downloads the right Maven version for you.
Anyone can build the project without installing Maven. On Windows, use `.\mvnw.cmd`.

| Command (inside `backend/`) | What it does |
|---|---|
| `.\mvnw.cmd compile` | Compile only |
| `.\mvnw.cmd test` | Compile + run tests (needs Docker, see [08](08-testing-with-postman.md)) |
| `.\mvnw.cmd spring-boot:run` | Start the backend |
| `.\mvnw.cmd package` | Build `target/fileshare-0.0.1-SNAPSHOT.jar` |

**Starters:** `spring-boot-starter-…` dependencies are bundles. One line in `pom.xml` brings in many libraries that work together.

**Alternative:** Gradle.

---

## 5. MongoDB 8.2

### What it is

A **document database**. Instead of tables with rows and columns (like MySQL/PostgreSQL),
it stores **documents** (JSON-like objects) in **collections**.

```
SQL (PostgreSQL)                         MongoDB
────────────────                         ───────
database                                 database      (here: "fileshare")
table                                    collection    (here: "shares", "storage", "fs.files", "fs.chunks")
row                                      document      { "code": "aB3xK9mQ2z", "sizeBytes": 7, ... }
column                                   field
fixed schema (CREATE TABLE)              flexible: the Java class Share.java defines the shape
JOIN between tables                      usually no joins: put related data in one document
```

### Your reason vs. an interview reason

You said: *"MongoDB is simpler and easier to use."* That's true at the start, because you don't write
`CREATE TABLE` or migrations. But be careful:

> **Easy to start is not the same as easy to get right.** The hard parts of this project
> (atomic updates, indexes, race conditions, cleanup after crashes) are the **same** in any database.
> You still had to solve all of them. See [06](06-concurrency.md) and [07](07-reliability.md).

A stronger answer connects the choice to **this project's data**:

| Why MongoDB fits *this* project | Where in the code |
|---|---|
| The data is **one self-contained thing per link** (name, size, expiry, counts). No users, no teams, no relations, so no joins needed. | [Share.java](../backend/src/main/java/com/example/fileshare/share/Share.java) |
| It has **atomic conditional updates on one document** (`findAndModify`): "add 1, but only if still allowed". Download limits and the storage quota need exactly this. | `ShareService.download`, `StorageQuota.reserve` |
| **TTL indexes**: MongoDB deletes old documents by itself after a time. | `Share.closedAt`, `@Indexed(expireAfterSeconds = …)` |
| **GridFS**: stores file bytes in the same database, in chunks, so the project needs only one storage system. | `GridFsTemplate` in `ShareService` |

### Honest weaknesses (know these, interviewers like honesty)

| Weakness | Why it matters |
|---|---|
| If the app grows (user accounts, teams, permissions, billing), data becomes **relational**. SQL databases handle relations and joins better. | Most real business data is relational. |
| Multi-document **transactions** in MongoDB need a *replica set*. The simple single-server Mongo in `compose.yaml` can't do them. | This project avoids needing them (see [07](07-reliability.md)). |
| **GridFS is not how big companies store files.** In production, file bytes go to *object storage* (Amazon S3, Google Cloud Storage, Cloudflare R2, MinIO), and the database stores only the details. | Good to say in an interview: "GridFS keeps the project simple. In production I'd use S3." |

### Learn SQL anyway

PostgreSQL is the most used database among professional developers in the Stack Overflow survey
(55.6% in 2025). Most backend job descriptions ask for SQL. The good news: **the ideas transfer.**
Here is the download-count logic from your code, written in PostgreSQL:

```sql
-- MongoDB version: findAndModify(query: active AND not expired AND count < max, update: $inc count)
UPDATE shares
SET    download_count = download_count + 1
WHERE  id = $1
  AND  status = 'ACTIVE'
  AND  expires_at > now()
  AND  (max_downloads IS NULL OR download_count < max_downloads)
RETURNING *;          -- returns nothing if the conditions failed → 410 Gone
```

Same idea: **check and change in one step inside the database.** If you understand it in Mongo, you understand it in SQL.

**Alternatives:** PostgreSQL, MySQL (SQL), Redis (in-memory, not for main data), DynamoDB (AWS document store).

**Study:** documents and collections, CRUD, query operators (`$gt`, `$lt`, `$ne`), update operators (`$set`, `$inc`, `$unset`),
indexes, `findAndModify`, TTL indexes, GridFS. Then basic SQL: `SELECT`, `JOIN`, `UPDATE … WHERE`, transactions.

---

## 6. Spring Data MongoDB (how Java talks to MongoDB)

Three tools, used for different jobs:

| Tool | What it's good at | Used for |
|---|---|---|
| `ShareRepository` (extends `MongoRepository`) | Simple find/save. Spring **writes the code for you** from the method name: `findByCode` becomes "find where code = ?". | `findByCode`, `insert` |
| `MongoTemplate` | Full control: conditional updates, `findAndModify`, `updateMulti` | All the atomic operations ([06](06-concurrency.md)) |
| `GridFsTemplate` | Store, find and delete file bytes in GridFS | `store`, `findOne`, `delete`, `getResource` |

**Why both repository and template?** The repository is short and clean for simple things.
The template is needed when you must say exactly *"update only if these conditions are true"*.

---

## 7. Apache Tika (tika-core)

**What it is:** a library that detects what a file **really** is by reading its first bytes
(*magic bytes*). For example, every PDF starts with `%PDF`, every PNG with `‰PNG`, every Windows program with `MZ`.

**Why:** the file name and the browser's `Content-Type` are chosen by the **uploader**, so they can lie.
A program renamed to `cv.pdf` is still a program. Tika reads the content, not the name.
Details: [05-security.md](05-security.md).

**Why only `tika-core`:** it's small and only does detection. The full Tika also extracts text from documents, which this project doesn't need.

**Alternative:** checking magic bytes by hand (fragile), or the `file` command on Linux.

---

## 8. Docker and Docker Compose

### The words

| Word | Meaning | In this project |
|---|---|---|
| **Image** | A packaged program plus everything it needs (like a frozen installer) | `mongo:8.2` |
| **Container** | A running copy of an image, isolated from your laptop | `fileshare-mongo` |
| **Volume** | A storage area that survives when the container is deleted | `mongo-data` (your uploaded files live here) |
| **Port mapping** | Connects a laptop port to a container port | `"127.0.0.1:27017:27017"` |
| **Compose** | One YAML file that starts several containers together | [compose.yaml](../compose.yaml) |
| **Dockerfile** | The recipe to build *your own* image | [backend/Dockerfile](../backend/Dockerfile) (**empty right now**) |

### Why Docker is an advantage (your "they said it's useful" made concrete)

1. **No installing MongoDB.** `docker compose up -d` and it's running, the same version (8.2) on every machine.
2. **Same everywhere.** "Works on my machine" problems disappear: your laptop, a teammate's laptop and the server run the same image.
3. **Easy to throw away.** Delete the container, start a fresh one. Your data stays in the volume.
4. **Tests use it too.** Testcontainers starts a real MongoDB in Docker for tests ([08](08-testing-with-postman.md)).
5. **Deployment.** Almost every company ships backends as containers (often on Kubernetes). Knowing Docker is expected.

### Read your compose.yaml line by line

| Lines | What it means |
|---|---|
| [2–8](../compose.yaml#L2-L8) | Start MongoDB 8.2. Keep its data in the `mongo-data` volume. |
| [6](../compose.yaml#L6) | `127.0.0.1:` means **only your laptop** can connect, not other computers on your Wi-Fi. A safety choice. |
| [13](../compose.yaml#L13) | `profiles: ["full"]`: the backend container starts only with `--profile full`. So `docker compose up -d` starts **MongoDB only**, and you run the backend from your IDE. |
| [17](../compose.yaml#L17) | Inside Docker, the database host is `mongo` (the service name), not `localhost`. This environment variable overrides `application.properties`. |
| [26](../compose.yaml#L26) | The frontend's API address is fixed into the JavaScript when it is built. |
| [34–35](../compose.yaml#L34-L35) | Declares the named volume. |

**Alternatives:** Podman (Docker-compatible). For production: Kubernetes, AWS ECS.

**Study:** image vs container, `docker ps`, `docker logs`, `docker exec`, volumes, ports, writing a Dockerfile
(multi-stage build for Java: build with Maven, run with a small JRE image). Then write the empty `backend/Dockerfile` yourself.

---

## 9. JUnit 5 and Testcontainers

- **JUnit 5:** the standard Java testing library (`@Test`, assertions).
- **Testcontainers:** starts a **real** MongoDB in Docker for the duration of the tests, then deletes it.
  Testing against the real database is better than a fake, because atomic operations and indexes behave exactly like production.

See [TestcontainersConfiguration.java](../backend/src/test/java/com/example/fileshare/TestcontainersConfiguration.java).
Small issue: tests use `mongo:latest` but compose uses `mongo:8.2`. Pin both to the same version so tests match reality.

---

## 10. Why this combination works together

| Need of a file-sharing app | Who solves it |
|---|---|
| Accept uploads, send downloads over HTTP | Spring Boot (Spring MVC + Tomcat) |
| Store link details (expiry, counts, status) | MongoDB `shares` collection |
| Store file bytes | MongoDB GridFS |
| "Only N downloads", "max 400 MB total", even with many users at once | MongoDB atomic `findAndModify` |
| Delete old records automatically | MongoDB TTL index |
| Reject disguised/dangerous files | Apache Tika |
| Delete expired files on a timer | Spring `@Scheduled` |
| Same database everywhere, one-command setup | Docker Compose |
| Prove it works with a real database | JUnit + Testcontainers |

---

## 11. What to study first (order)

1. **Java basics:** OOP, collections, exceptions, records, lambdas/streams, `java.time`
2. **HTTP basics:** methods (GET/POST/DELETE), status codes (200, 201, 204, 400, 403, 404, 410, 413, 415, 507), headers, JSON, multipart form data
3. **Spring Boot core:** [02-spring-boot-basics.md](02-spring-boot-basics.md)
4. **MongoDB basics:** CRUD, update operators, indexes ([03-data-model.md](03-data-model.md))
5. **Docker basics:** images, containers, volumes, compose
6. **Then:** concurrency, security, reliability (docs 05–07)
7. **In parallel, every day:** SQL basics and DSA practice (for interviews)

---

## 12. The interview answer (rewrite this in your own words)

> "The backend is Java 21 with Spring Boot, because it's the standard for Java backends and gives me
> the web server, JSON handling, dependency injection and scheduling. I chose MongoDB because each link is
> one self-contained document with no relationships, and MongoDB gives me atomic conditional updates on a
> single document, which is exactly what download limits and the storage quota need. It also has TTL indexes
> for automatic cleanup and GridFS for storing files. In production I'd move file bytes to object storage like S3.
> Docker Compose gives a one-command setup with the same MongoDB version everywhere, and Testcontainers
> lets my tests run against a real MongoDB."

**Don't memorise this.** Say it out loud in your own words until you can explain each sentence if someone asks "why?".

---

## Checkpoint

Answer without looking. Then open the answers.

1. What does Spring Boot's *auto-configuration* do?
2. Why is `findByCode` in `ShareRepository` only declared, never written?
3. Give two reasons MongoDB fits this project that are **about the data**, not about ease.
4. Where would file bytes go in a production system, and why?
5. What does `127.0.0.1:` in front of a port mapping do?
6. Why does `docker compose up -d` start only MongoDB?
7. Why use Tika instead of checking the file's extension?

<details>
<summary>Answers</summary>

1. It looks at the libraries on your classpath (from `pom.xml`) and sets them up with sensible defaults. Example: it sees the MongoDB starter and creates the connection, `MongoTemplate` and `GridFsTemplate` for you.
2. Spring Data reads the method name (`findBy` + `Code`) and generates the query `{ code: ? }` when the app starts.
3. (a) Each link is one self-contained record with no relations, so no joins. (b) Atomic conditional updates on one document fit download limits and quota. (Also: TTL indexes, GridFS.)
4. Object storage (S3, GCS, R2, MinIO). It's cheaper, scales almost without limit, can serve files directly through a CDN or pre-signed URLs, and keeps big binary data out of the database.
5. The port is reachable only from your own laptop, not from other machines on the network.
6. The `backend` and `frontend` services have `profiles: ["full"]`, so they only start with `--profile full`.
7. The extension is chosen by the uploader and can lie. Tika reads the file's actual first bytes.

</details>

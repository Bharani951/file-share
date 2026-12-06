# File Share (P03) — README (start here)

**Project 3** on the TanStack + Spring Boot + MongoDB track. A small website: upload a file, get a link, and the link stops working after a set time or number of downloads. Then the file is deleted. No login, no AI, no third party.

|                  |                                                                                                                                                                                     |
| ---------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Requirements** | `file-share/REQUIREMENTS.md` (confirmed November 19, 2026)                                                                                                                          |
| **Design**       | Design canvas **File Share (P03) — Design**: 5 upload states, 3 download states, 2 phone screens, Foundations                                                                       |
| **Status**       | Guides written. Frontend built and browser-tested; backend written (with its full `pom.xml` and Maven Wrapper) but not yet compiled (see the note at the top of BACKEND-1-SETUP.md) |

---

## 1. The tech stack

| Layer               | Technology                                    | Version          | What it does here                                                   |
| ------------------- | --------------------------------------------- | ---------------- | ------------------------------------------------------------------- |
| Frontend            | React + Vite + TypeScript                     | 19.3 / 8.3 / 6.0 | Single-page app on port 3000                                        |
| Routing             | TanStack Router                               | 1.170            | `/` and `/f/$code`, with loaders and expired / not-found screens    |
| Server state        | TanStack Query                                | 5.108            | Upload mutation, file info, `useQueries` for the table, status pill |
| Forms               | TanStack Form                                 | 1.33             | File picker + validation, expiry and download-limit choices         |
| Tables              | TanStack Table                                | **9.3**          | "Your recent uploads" (data from `localStorage`)                    |
| Upload progress     | `XMLHttpRequest`                              | browser          | `fetch` can't report upload progress                                |
| Fonts               | `@fontsource-variable`                        | 5.3              | Inter, Space Grotesk, JetBrains Mono, bundled (no Google)           |
| Backend             | Spring Boot (Web MVC, Data MongoDB, DevTools) | 4.1.x            | REST API, multipart, streaming, `@Scheduled` cleanup                |
| Language            | Java                                          | 21               |                                                                     |
| File-type detection | Apache Tika (`tika-core`)                     | 3.3.x            | Reads the real type from the file's first bytes                     |
| Database            | MongoDB + GridFS                              | 8.2              | `shares`, `storage`, and the bytes in `fs.files` / `fs.chunks`      |
| Database GUI        | MongoDB Compass                               | —                | `mongodb://localhost:27017` → the Docker container                  |
| API testing         | Postman (+ Newman)                            | —                | 22 requests with automatic checks                                   |
| Tests               | JUnit 5, AssertJ, Testcontainers              | TC 2.0.x         | 18 unit + 7 integration tests                                       |
| Containers          | Docker Desktop, Compose v2, nginx             | nginx 1.28       | MongoDB in dev; everything in Docker mode                           |

---

## 2. Which file is which

| File                                         | What's in it                                                                                                                                                                                     | Read it when…                          |
| -------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | -------------------------------------- |
| **README.md** (this file)                    | Stack, order, folder map, **command cheat sheet**                                                                                                                                                | First, and whenever you need a command |
| **REQUIREMENTS.md**                          | Every functional and non-functional requirement, the API contract                                                                                                                                | To check what "done" means             |
| **DATABASE.md**                              | MongoDB in Docker, **Compass connection**, data model, GridFS, indexes, mongosh                                                                                                                  | Step 1                                 |
| **BACKEND-1-SETUP.md**                       | API overview, Java install, start.spring.io, Tika, config, ping (Parts A–B)                                                                                                                      | Step 2                                 |
| **BACKEND-2-FEATURE.md**                     | The share feature, part 1: document, codes, file names, **Tika type check**, storage quota (C1–C11)                                                                                              | Step 2                                 |
| **BACKEND-3-SERVICE.md**                     | DTOs, **ShareService**, controller, cleanup job, error handler, Checkpoint 2 (C12–C16)                                                                                                           | Step 2                                 |
| **BACKEND-4-TESTS.md**                       | Unit + integration tests, experiments, Dockerfile (Parts D–E)                                                                                                                                    | Step 5                                 |
| **POSTMAN.md**                               | Two paths: **1A** Postman app only (test files made by hand in a Desktop folder, nothing saved in the project) or the imported 22-request collection; what each request checks; Newman           | Step 3                                 |
| **FRONTEND-1-SETUP.md**                      | Overview, Node install, TanStack setup, `styles.css` (Part A, B1–B3)                                                                                                                             | Step 4                                 |
| **FRONTEND-2-FOUNDATION.md**                 | Router, API client, helpers, header (B4–B11, Checkpoint 1)                                                                                                                                       | Step 4                                 |
| **FRONTEND-3-UPLOAD.md**                     | Upload page: Form, progress, label card, recent uploads table (Part C)                                                                                                                           | Step 4                                 |
| **FRONTEND-4-DOWNLOAD.md**                   | Download page, expired / not found, Dockerfile (Parts D–E)                                                                                                                                       | Step 4                                 |
| **DOCKER.md**                                | Whole app in Docker, `run.ps1`                                                                                                                                                                   | Step 6                                 |
| `postman/file-share.postman_collection.json` | The Postman collection (also at the end of POSTMAN.md)                                                                                                                                           | Step 3                                 |
| **LEARNING.md**                              | The concepts behind the project, taught from the ground up: multipart, streaming, CORS, atomic updates, GridFS, TTL, Spring, TanStack, testing, Docker, a debugging playbook, a 7-day study plan | Before and while building              |
| **STUDY-GUIDE.md**                           | How the whole project works: every request traced through the files, design decisions, security, races, self-tests, interview questions                                                          | After the build                        |
| **PLAYBOOK.md** (`stack-playbook/`)          | One approach for every TanStack + Spring Boot + MongoDB project: phases, patterns, cheat sheet, next projects                                                                                    | Before your next project               |

---

## 3. Build order

| Step | Guide               | You get                                                                  | Requirements covered                    |
| ---- | ------------------- | ------------------------------------------------------------------------ | --------------------------------------- |
| 1    | DATABASE.md         | MongoDB in Docker, visible in Compass                                    | —                                       |
| 2    | BACKEND-1, 2, 3     | The full API: upload, info, download, delete, type check, quota, cleanup | FR-1 to FR-28 (server side)             |
| 3    | POSTMAN.md          | Every endpoint and every error checked                                   | 400 / 403 / 404 / 410 / 413 / 415 / 507 |
| 4    | FRONTEND-1, 2, 3, 4 | The website, matching the design canvas                                  | FR-1 to FR-25 (client side)             |
| 5    | BACKEND-4-TESTS.md  | 26 automated tests, incl. the 20-person race                             | Consistency, testability                |
| 6    | DOCKER.md           | `.\run.ps1 start`                                                        | Portability                             |

**The rhythm for every step (same as P02):** read the "What/why" boxes → type the code → run the checkpoint → **break it on purpose** (each guide has experiments) → commit → answer "Check yourself" in `LEARNINGS.md`.

Why the backend comes fully before the frontend this time: the API is small (5 endpoints) but full of rules. With Postman proving every rule first, any bug you meet in step 4 is a frontend bug.

---

## 4. The finished folder

```
file-share/
├── README.md, REQUIREMENTS.md, LEARNINGS.md
├── compose.yaml                MongoDB (always) + backend + frontend (profile "full")
├── run.ps1 / run.sh            one-command start / stop / logs / status
├── postman/
│   ├── file-share.postman_collection.json
│   └── test-files/             (not in Git) notes.txt, setup.pdf, fake.docx, page.txt, too-big.pdf
├── backend/                    Spring Boot (Java 21)
│   └── src/main/java/com/example/fileshare/
│       ├── config/             AppProperties, ClockConfig, WebConfig (CORS)
│       ├── common/             PingController, GlobalExceptionHandler
│       └── share/              Share, ShareService, ShareController, FileTypeChecker,
│                               StorageQuota, CleanupJob, codes, exceptions, dto/
└── frontend/                   TanStack (React + Vite)
    └── src/
        ├── routes/             __root, index (upload), f.$code (download)
        ├── components/         UploadPanel, ResultLabel, RecentUploads, ChoiceGroup, ...
        └── lib/                api.ts, format.ts, recentUploads.ts, useNow.ts
```

---

## 5. Command cheat sheet

All commands are **Windows PowerShell**, run from the **project root** (`file-share/`) unless the line says `cd`.
On macOS / Linux / Git Bash: `./run.sh` instead of `.\run.ps1`, and `./mvnw` instead of `.\mvnw.cmd`.

### Which mode?

| I want to…                                    | Mode                          |
| --------------------------------------------- | ----------------------------- |
| Write or change code                          | **Dev mode** (instant reload) |
| Show the project / check the production build | **Docker mode**               |
| Run the automated tests                       | **Tests**                     |
| Check the API by hand or all at once          | **Postman / Newman**          |

> ⚠️ Never run Dev mode and Docker mode at the same time: both use ports **3000** and **8080**.
> ⚠️ P02's `shortener-mongo` uses port **27017** too: `docker stop shortener-mongo` first.

### Dev mode (three terminals)

| Step                                | Terminal      | Command                      | Stop with             |
| ----------------------------------- | ------------- | ---------------------------- | --------------------- |
| 1. Database                         | project root  | `docker compose up -d`       | `docker compose stop` |
| 2. Backend → http://localhost:8080  | `cd backend`  | `.\mvnw.cmd spring-boot:run` | Ctrl + C              |
| 3. Frontend → http://localhost:3000 | `cd frontend` | `npm run dev`                | Ctrl + C              |

| Also useful                                 | Command                                                                                            |
| ------------------------------------------- | -------------------------------------------------------------------------------------------------- |
| First time, or after `package.json` changed | `cd frontend` then `npm install`                                                                   |
| Is the backend alive?                       | `curl.exe http://localhost:8080/api/ping`                                                          |
| Upload from the terminal                    | `curl.exe -F "file=@notes.txt" -F "expiry=1h" -F "maxDownloads=1" http://localhost:8080/api/files` |
| File info                                   | `curl.exe http://localhost:8080/api/files/CODE`                                                    |
| Backend after changing `pom.xml`            | Ctrl + C, then `.\mvnw.cmd spring-boot:run` again                                                  |
| Type-check the frontend                     | `cd frontend` then `npx tsc --noEmit`                                                              |

### Docker mode

| Task                                         | Command                                                                 |
| -------------------------------------------- | ----------------------------------------------------------------------- |
| Start everything (build, wait, open browser) | `.\run.ps1 start`                                                       |
| Stop everything (files kept)                 | `.\run.ps1 stop`                                                        |
| Status / live logs                           | `.\run.ps1 status` · `.\run.ps1 logs`                                   |
| **After changing code**                      | `.\run.ps1 start` (rebuilds what changed)                               |
| Rebuild one part                             | `docker compose --profile full up -d --build backend` (or `frontend`)   |
| Rebuild from scratch                         | `docker compose --profile full build --no-cache` then `.\run.ps1 start` |
| ⚠️ Delete **all files and links**            | `docker compose --profile full down -v`                                 |
| Free disk space                              | `docker system prune`                                                   |

### Tests

| Task                                        | Command                                                                                  |
| ------------------------------------------- | ---------------------------------------------------------------------------------------- |
| All backend tests (Docker Desktop running)  | `cd backend` then `.\mvnw.cmd test` → **26 tests, 0 failures**                           |
| One test class                              | `.\mvnw.cmd test "-Dtest=FileTypeCheckerTest"`                                           |
| Only compile the tests                      | `.\mvnw.cmd test-compile`                                                                |
| The whole API with Newman (backend running) | `newman run postman\file-share.postman_collection.json --working-dir postman\test-files` |

### Build without Docker

| Task                              | Command                                         | Output                                        |
| --------------------------------- | ----------------------------------------------- | --------------------------------------------- |
| Backend jar (also runs the tests) | `cd backend` then `.\mvnw.cmd package`          | `backend/target/fileshare-0.0.1-SNAPSHOT.jar` |
| Run that jar                      | `java -jar target\fileshare-0.0.1-SNAPSHOT.jar` | backend on :8080                              |
| Frontend static files             | `cd frontend` then `npm run build`              | `frontend/dist/`                              |
| Preview the built frontend        | `npm run preview`                               | http://localhost:4173                         |

### Database (MongoDB in Docker)

| Task                           | Command                                                                      |
| ------------------------------ | ---------------------------------------------------------------------------- |
| Compass                        | **New Connection** → `mongodb://localhost:27017` → database `fileshare`      |
| Shell inside the container     | `docker exec -it fileshare-mongo mongosh fileshare`                          |
| All links (in mongosh)         | `db.shares.find({}, { _id: 0, _class: 0, deleteCodeHash: 0 })`               |
| Space used (in mongosh)        | `db.storage.findOne()`                                                       |
| Stored files (in mongosh)      | `db.fs.files.find({}, { filename: 1, length: 1, uploadDate: 1 })`            |
| Indexes (in mongosh)           | `db.shares.getIndexes()`                                                     |
| Expire a link now (in mongosh) | `db.shares.updateOne({ code: "CODE" }, { $set: { expiresAt: new Date() } })` |

### Ports

| Port  | What                            | Open                           |
| ----- | ------------------------------- | ------------------------------ |
| 3000  | Frontend                        | http://localhost:3000          |
| 8080  | Backend API, uploads, downloads | http://localhost:8080/api/ping |
| 27017 | MongoDB                         | Compass only                   |

### Quick fixes

| Problem                                                              | Fix                                                                                                                           |
| -------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- |
| `port is already allocated`                                          | Stop the other mode, or `docker stop shortener-mongo`                                                                         |
| `error during connect` / `Could not find a valid Docker environment` | Start Docker Desktop, wait for **Engine running**                                                                             |
| `.\run.ps1 cannot be loaded`                                         | Once: `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`                                                                   |
| Page says **Backend offline**                                        | Backend starting (wait 20 s) or crashed (read the first `ERROR`)                                                              |
| Upload → _Can't reach the server_                                    | Backend down, or app opened on `127.0.0.1` instead of `localhost` (CORS)                                                      |
| Postman can't find `notes.txt`                                       | Settings → General → Working directory → `postman\test-files`                                                                 |
| Postman path A: where do the test files go / how do I attach one?    | POSTMAN.md 1A, Step 2 (`Desktop\postman-test-files`) and Step 4 (Body → form-data → `file` row → **File** → **Select Files**) |
| `.\mvnw.cmd` "not recognized"                                        | `cd backend` first                                                                                                            |
| Expired files still in `fs.chunks`                                   | The cleanup job runs inside the backend, every 10 min: is it running?                                                         |
| Compass shows no `fileshare` database                                | Nothing uploaded yet, or Compass is on a different MongoDB: DATABASE.md, section 5a                                           |
| "Which file does this code go in?"                                   | The **File:** line above every code block; full checklists in BACKEND-1-SETUP.md (A5) and FRONTEND-1-SETUP.md                 |

---

## 6. Known limitations (keep these in your final README)

- No accounts: "your uploads" live only in your browser's `localStorage` (with their delete codes).
- One backend instance: two backends would both run the cleanup job (real systems use a lock such as ShedLock).
- A very slow download (10+ minutes) of a link that just closed can be cut when the cleanup job deletes the bytes.
- No resumable downloads (HTTP Range), no virus scanning, no rate limiting.
- Runs locally with Docker; not deployed to a public URL.

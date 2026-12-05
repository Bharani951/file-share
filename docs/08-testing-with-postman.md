# 08 · Run the backend and test it: Postman, curl, and automated tests

**Goal:** you can start the backend, test **every** endpoint and **every** error by hand in Postman,
look inside the database, and know what automated tests exist (and which are missing).

All commands are for **PowerShell** on Windows, run from the project folder (`file-share`) unless it says otherwise.

---

## 1. Start everything

### Step 1: start Docker Desktop

Open the **Docker Desktop** app and wait until it says it's running. Check:

```powershell
docker ps
```

No error = good. (Error `failed to connect to the docker API` = Docker Desktop isn't running yet.)

### Step 2: start MongoDB

```powershell
docker compose up -d
docker ps          # you should see "fileshare-mongo ... Up"
```

This starts **only MongoDB**, because the backend and frontend services have `profiles: ["full"]` in [compose.yaml](../compose.yaml).

### Step 3: start the backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Wait for a line like `Started FileshareApplication in 3.2 seconds`. **Keep this window open.** Logs (like the cleanup messages) appear here.
Stop the backend with `Ctrl + C`.

### Step 4: check it's alive

Open http://localhost:8080/api/ping in a browser → `{"status":"ok"}`.

> **Don't use `.\run.ps1 start` yet.** It builds the backend and frontend images, but [backend/Dockerfile](../backend/Dockerfile) is empty
> and there's no `frontend/` folder, so it fails.

**Alternative without compose:** `.\mvnw.cmd spring-boot:test-run` (inside `backend/`) starts the app with a **throwaway** MongoDB
from Testcontainers ([TestFileshareApplication.java](../backend/src/test/java/com/example/fileshare/TestFileshareApplication.java)).
Data is lost when you stop it.

### Stop everything

```powershell
# Ctrl + C in the backend window, then:
docker compose down        # stops MongoDB; your data stays in the volume
```

---

## 2. Set up Postman

1. Install the **Postman desktop app** (postman.com/downloads). The web version can't reach `localhost` without an extra agent.
2. Click **New → Collection**, name it `File Share`.
3. Click the collection → **Variables** tab → add:

| Variable | Initial value |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `code` | *(empty)* |
| `deleteCode` | *(empty)* |

4. Click **Save**.

Now `{{baseUrl}}` in any request means `http://localhost:8080`. The upload request fills `code` and `deleteCode` automatically (below).

---

## 3. The happy path (do these in order)

### Request 1: Ping

| | |
|---|---|
| Method | `GET` |
| URL | `{{baseUrl}}/api/ping` |
| Expect | `200` `{"status":"ok"}` |

### Request 2: Upload

| | |
|---|---|
| Method | `POST` |
| URL | `{{baseUrl}}/api/files` |
| Body | **form-data** (not raw, not binary) |

In the **Body → form-data** table:

| Key | Type (hover the key cell to switch Text/File) | Value |
|---|---|---|
| `file` | **File** | choose a small `.txt`, `.pdf`, `.png` or `.jpg` |
| `expiry` | Text | `1h` |
| `maxDownloads` | Text | `5` |

**Don't add a `Content-Type` header yourself.** Postman sets `multipart/form-data` with the right *boundary*. If you set it by hand, it breaks.

To save the codes automatically, open **Scripts → Post-response** (older Postman: the **Tests** tab) and paste:

```js
const body = pm.response.json();
pm.collectionVariables.set("code", body.code);
pm.collectionVariables.set("deleteCode", body.deleteCode);
pm.test("Status is 201 Created", () => pm.response.to.have.status(201));
```

**Send.** Expect:
- Status **`201 Created`**
- **Headers** tab: `Location: /api/files/<code>`
- Body:

```json
{
  "code": "aB3xK9mQ2z",
  "url": "http://localhost:3000/f/aB3xK9mQ2z",
  "deleteCode": "K7QM-29XD-HP4R",
  "name": "test.txt",
  "size": 7,
  "type": "text/plain",
  "expiresAt": "2026-11-30T11:15:00.123456Z",
  "maxDownloads": 5
}
```

> No test file? Make one: `Set-Content test.txt "hello"` (7 bytes: `hello` + a line break).

### Request 3: Info

| | |
|---|---|
| Method | `GET` |
| URL | `{{baseUrl}}/api/files/{{code}}` |
| Expect | `200`, with `secondsLeft` about 3600 and `downloadsLeft: 5` |

Send it 3 times. `downloadsLeft` stays 5: **info never changes anything**.

### Request 4: Download

| | |
|---|---|
| Method | `GET` |
| URL | `{{baseUrl}}/api/files/{{code}}/download` |
| Expect | `200`, the file content in the body |

Look at the **Headers** tab of the response and find each header from [04](04-request-flows.md#3-download-get-apifilescodedownload):
`Content-Type`, `Content-Length`, `Content-Disposition: attachment; filename=…`, `X-Content-Type-Options: nosniff`,
`Content-Security-Policy: sandbox`, `Cache-Control: no-store`.

To save the file to disk, use the small arrow next to **Send → Send and Download**.

Now send **Info** again: `downloadsLeft: 4`.

### Request 5: Delete

| | |
|---|---|
| Method | `DELETE` |
| URL | `{{baseUrl}}/api/files/{{code}}` |
| Headers | `X-Delete-Code` = `{{deleteCode}}` |
| Expect | `204 No Content`, empty body |

Then:
- **Info** again → `410` "Link expired"
- **Delete** again → `410` (already deleted)

---

## 4. Every error case

Every error comes back as **ProblemDetail** JSON with `Content-Type: application/problem+json`:

```json
{ "type": "about:blank", "title": "Invalid upload", "status": 400, "detail": "expiry must be 1h, 1d or 7d", "instance": "/api/files" }
```

Do each test, and **predict the status before you press Send**. If you predicted wrong, find out why in the code.

| # | Test | How | Expect |
|---|---|---|---|
| 1 | No file | Upload with the `file` row unticked | `400` Missing input |
| 2 | Bad expiry | `expiry` = `2h` | `400` "expiry must be 1h, 1d or 7d" |
| 3 | Bad limit | `maxDownloads` = `3` | `400` "maxDownloads must be 1, 5 or unlimited" |
| 4 | Defaults | Upload with **only** `file` | `201`, `maxDownloads: 5`, expires in 1 day |
| 5 | Empty file | `New-Item empty.txt`, upload it | `400` "Choose a file to upload…" |
| 6 | Extension not allowed | Upload a `.csv` or `.gif` | `415` "Files ending in .csv can't be shared." |
| 7 | Fake PDF | `Set-Content fake.pdf "hello"`, upload | `415` "Its name says PDF, but its content is plain text." |
| 8 | Program as PDF | `Copy-Item C:\Windows\System32\notepad.exe .\notepad.pdf`, upload | `415` "…a Windows program." |
| 9 | Too big | Make a 110 MB file (below), upload | `413` "The limit is 100 MB per file." |
| 10 | Unknown link | `GET {{baseUrl}}/api/files/doesnotexist` | `404` Link not found |
| 11 | Download limit | Upload with `maxDownloads` = `1`, download twice | `200`, then `410` |
| 12 | Wrong delete code | Delete with `X-Delete-Code` = `AAAA-BBBB-CCCC` | `403` Wrong delete code |
| 13 | Missing header | Delete with no `X-Delete-Code` header | `400` Missing input |
| 14 | Messy delete code | Upload a new file, then delete it with its code typed in lowercase with spaces (`k7qm 29xd hp4r`) | `204`, thanks to `normalize` |

**Make a 110 MB file** (the content doesn't matter, it's rejected before the type check):

```powershell
$f = [IO.File]::Create("$PWD\big.txt"); $f.SetLength(110MB); $f.Close()
```

---

## 5. Special scenarios

### 5a. Storage full (507)

The total limit is 400 MB, which takes a while to fill. Start the backend with a **1 MB** limit just for this test:

```powershell
# in backend/ (the quotes are needed in PowerShell)
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.total-storage=1MB"
```

Make a 600 KB text file and upload it twice:

```powershell
Set-Content 600kb.txt ("a" * 600000) -NoNewline
```

First upload `201`, second `507` "Storage is full". (If earlier tests left active files, even the first may give 507.
Check `db.storage.find()` in mongosh. That's correct behavior too.)

Restart normally afterwards (without the argument).

### 5b. Expiry by time, without waiting an hour

Upload a file, copy its `code`, then change its expiry in the database:

```powershell
docker exec -it fileshare-mongo mongosh fileshare
```
```js
db.shares.updateOne({ code: "PUT_CODE_HERE" }, { $set: { expiresAt: new Date(Date.now() - 1000) } })
```

Now in Postman: **Info → 410**, **Download → 410**, even though cleanup hasn't run. (Why? [04](04-request-flows.md), checkpoint 6.)

### 5c. Watch the cleanup job

Right after 5b, restart the backend. About 30 seconds after start, the log shows:

```
Cleanup: 1 links expired, 1 files deleted, 0 orphan files deleted
```

In mongosh: `db.shares.find({ code: "PUT_CODE_HERE" })` now has `status: "EXPIRED"`, a `closedAt`, and **no** `gridFsId`.
`db.storage.find()` went down by the file's size.

### 5d. 20 downloads at the same moment

See [06-concurrency.md, section 7](06-concurrency.md#7-see-it-with-your-own-eyes). Exactly `maxDownloads` succeed.

---

## 6. Look inside the database

```powershell
docker exec -it fileshare-mongo mongosh fileshare
```
```js
db.shares.find()
db.storage.find()
db.fs.files.find()
db.shares.getIndexes()
exit
```

More commands in [03-data-model.md, section 8](03-data-model.md#8-look-at-the-data-yourself). GUI option: **MongoDB Compass** → `mongodb://localhost:27017`.

---

## 7. The same tests with curl (no Postman)

`curl.exe` comes with Windows 10/11. Write `curl.exe`, not `curl` (on older PowerShell, `curl` is a different command).

```powershell
# upload (-i shows status and headers)
curl.exe -i -F "file=@test.txt" -F expiry=1h -F maxDownloads=5 http://localhost:8080/api/files

# info
curl.exe -i http://localhost:8080/api/files/CODE

# download to a file
curl.exe -o downloaded.txt http://localhost:8080/api/files/CODE/download

# delete
curl.exe -i -X DELETE -H "X-Delete-Code: XXXX-XXXX-XXXX" http://localhost:8080/api/files/CODE
```

---

## 8. Automated tests

### What exists right now

| File | State |
|---|---|
| [FileshareApplicationTests.java](../backend/src/test/java/com/example/fileshare/FileshareApplicationTests.java) | Works: starts the whole app with a real MongoDB (Testcontainers) and checks it starts |
| [TestcontainersConfiguration.java](../backend/src/test/java/com/example/fileshare/TestcontainersConfiguration.java) | Works: provides the MongoDB container (`mongo:latest`, better: pin to `mongo:8.2` like compose) |
| `FileNamesTest`, `DeleteCodesTest`, `CodeGeneratorTest`, `FileTypeCheckerTest` | **Empty (0 bytes)** |
| `MutableClock`, `TestClockConfiguration`, `ShareServiceIntegrationTest` | **Empty (0 bytes)** |

Run the tests (inside `backend/`, **Docker must be running** for Testcontainers):

```powershell
.\mvnw.cmd test                       # all tests
.\mvnw.cmd test -Dtest=FileNamesTest  # one test class
```

### Why `Clock` is injected (the answer to [04](04-request-flows.md)'s "Break it" #2)

Links expire after 1 hour, 1 day or 7 days. A test can't wait 7 days. Since every class asks for a `Clock` bean
instead of calling `Instant.now()`, a test can provide a **fake clock it controls**:

```
real app:  ClockConfig      → Clock.systemUTC()         (real time)
tests:     MutableClock     → a clock you move forward by hand: clock.advance(Duration.ofHours(2))
```

Then "upload with expiry 1h → advance the clock 2 hours → download → expect 410" runs in milliseconds.
`MutableClock` and `TestClockConfiguration` were meant to do this, but they're empty.

### Write the missing tests yourself (the best exercise in this whole folder)

Start with the easiest. Here's the **shape** of one test, so you see the pattern:

```java
package com.example.fileshare.share;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FileNamesTest {

    @Test
    void keepsOnlyTheLastPartOfAPath() {
        assertEquals("passwd", FileNames.clean("../../etc/passwd"));
        assertEquals("a.txt", FileNames.clean("C:\\Users\\me\\a.txt"));
    }
}
```

Then write the rest **without AI writing them for you**. Ideas, in order of difficulty:

| Test file | Test ideas |
|---|---|
| `FileNamesTest` | removes `\r\n` and `"`; `""`, `"."` and `".."` become `"file"`; a 300-character name is cut to 200 and keeps its extension; `extension("Q3.PDF")` is `"pdf"` |
| `CodeGeneratorTest` | code length is 10; only letters and digits; 1,000 codes are all different |
| `DeleteCodesTest` | format matches `XXXX-XXXX-XXXX`; `matches(code, hash(code))` is true; a wrong code is false; lowercase-with-spaces still matches; `null` is false |
| `FileTypeCheckerTest` | a real PDF passes; a text file named `.pdf` is rejected; a `.csv` is rejected (use `MockMultipartFile`) |
| `MutableClock` | a `Clock` subclass holding an `Instant` you can `advance(Duration)` |
| `TestClockConfiguration` | a `@TestConfiguration` providing `MutableClock` as the `Clock` bean |
| `ShareServiceIntegrationTest` | upload → info → download counts; limit 1 → second download throws `ShareGoneException`; advance clock past expiry → gone; wrong delete code → `WrongDeleteCodeException`; quota full → `StorageFullException`; 20 threads downloading a limit-5 link → exactly 5 succeed |

---

## 9. Troubleshooting

| Problem | Cause | Fix |
|---|---|---|
| `failed to connect to the docker API` | Docker Desktop not running | Start Docker Desktop |
| Backend log: timeout / connection refused to `localhost:27017` | MongoDB not running | `docker compose up -d` |
| `Port 8080 was already in use` | Another backend is running | Stop it, or add `"-Dspring-boot.run.arguments=--server.port=8081"` |
| Postman: `ECONNREFUSED` / "Could not send request" | Backend not running | Start it (step 3). If it still hangs, try `http://127.0.0.1:8080` |
| Upload returns `415` for a real file | Extension not on the allowlist | Allowed: `pdf jpg jpeg png webp docx xlsx pptx txt` |
| Unexpected `507` | Earlier tests filled the counter | Check `db.storage.find()`. To wipe **all** local data: `docker compose down -v` (**deletes every file and link**) |
| `.\run.ps1 start` fails | Empty Dockerfile, no frontend folder | Use steps 2–3 instead |

---

## Checkpoint

1. Why does `docker compose up -d` start only MongoDB?
2. Why must you **not** set the `Content-Type` header yourself for the upload?
3. What proves that `info` doesn't use up downloads?
4. How can you test the 7-day expiry in a few seconds (two ways)?
5. Why do all the tests in Postman work even though CORS only allows `localhost:3000`?

<details>
<summary>Answers</summary>

1. `backend` and `frontend` have `profiles: ["full"]` and only start with `--profile full`.
2. Multipart bodies need a *boundary* string in the header that matches the body. Postman generates both; a hand-written header has the wrong (or no) boundary.
3. Calling info several times leaves `downloadsLeft` unchanged; it only drops after a download.
4. By hand: change `expiresAt` in mongosh. In tests: inject a `MutableClock` and advance it.
5. CORS is enforced by **browsers** only. Postman isn't a browser, so it ignores CORS.

</details>

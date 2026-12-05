# 04 · Request flows: what happens, step by step

**Goal:** for each endpoint, you can say every step from "request arrives" to "response leaves",
name the class and line for each step, and say which error can happen where.

Keep [ShareController.java](../backend/src/main/java/com/example/fileshare/share/ShareController.java) and
[ShareService.java](../backend/src/main/java/com/example/fileshare/share/ShareService.java) open while you read.
Try each flow in Postman ([08](08-testing-with-postman.md)) right after reading it.

---

## 1. Upload: `POST /api/files`

### The request

A **multipart/form-data** request (the format browsers use for forms with files). It has 3 parts:

| Part | Type | Example | Required? |
|---|---|---|---|
| `file` | file | `cv.pdf` | yes |
| `expiry` | text | `1h`, `1d`, `7d` | no, default `1d` |
| `maxDownloads` | text | `1`, `5`, `unlimited` | no, default `5` |

### The steps

```
Browser/Postman
   │  POST /api/files  (multipart)
   ▼
[0] Tomcat + Spring: save the upload to a temp file on disk; reject > 100 MB  ─────────▶ 413
   │
   ▼
[1] ShareController.upload  (line 46)
   │
   ▼
ShareService.upload  (line 72)
   ├─[2] parse expiry + maxDownloads  ─────────────────────────────────────────────────▶ 400
   ├─[3] file missing or empty?  ──────────────────────────────────────────────────────▶ 400
   ├─[4] size > 100 MB?  ──────────────────────────────────────────────────────────────▶ 413
   ├─[5] clean the file name
   ├─[6] check the REAL file type (Tika)  ─────────────────────────────────────────────▶ 415
   ├─[7] reserve space in the quota  ──────────────────────────────────────────────────▶ 507
   ├─[8] stream the bytes into GridFS            ┐
   ├─[9] make a delete code, hash it             │ if anything here fails:
   └─[10] insert the link document (new code)    ┘ delete the bytes + release the space
   │
   ▼
[11] ShareController builds the response: 201 Created + Location header + JSON
```

### Each step explained

**[0] Before your code runs.** Spring and Tomcat read the multipart request. Files bigger than
`spring.servlet.multipart.max-file-size` (= your `app.max-file-size`, 100 MB) are rejected right here with
`MaxUploadSizeExceededException`. [GlobalExceptionHandler](../backend/src/main/java/com/example/fileshare/common/GlobalExceptionHandler.java#L53-L57) turns it into **413**.
The upload is saved to a **temporary file on disk**, so later steps can read it more than once
(Tika reads it, the Office check reads it, GridFS reads it) without keeping it in memory.

**[1] Controller** ([line 46–57](../backend/src/main/java/com/example/fileshare/share/ShareController.java#L46-L57)). It takes the 3 parts and calls the service. No rules here.

**[2] Parse the options first** ([line 74–75](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L74-L75)).
The comment says *"Check everything that costs nothing first."* Checking a short text costs nothing.
Reading a 100 MB file costs a lot. **Cheap checks first** means bad requests fail fast and waste nothing.

**[3] Empty file** ([line 76–78](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L76-L78)) → `BadUploadException` → **400**.

**[4] Size again** ([line 79–82](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L79-L82)). Spring already checked in step 0.
This is a **second safety net** (*defense in depth*): if someone changes the multipart setting, the rule still holds.

**[5] Clean the name** ([line 83](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L83)). `../../etc/passwd` becomes `passwd`. Line breaks and quotes are removed. Details in [05](05-security.md).

**[6] Real file type** ([line 86](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L86)). `FileTypeChecker.check` reads the first bytes.
A program renamed `cv.pdf` → **415**. It returns the real content type, which is stored and later sent in downloads.

**[7] Reserve space** ([line 89](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L89)). "Add my size to `usedBytes`, **only if** it stays ≤ 400 MB", in one atomic step.
If it doesn't fit → `StorageFullException` → **507**. **Why before storing?** Like booking a hotel room before you travel:
the space is held for you, and two uploads at the same moment can't both squeeze in. See [06](06-concurrency.md).

**[8] Store the bytes** ([line 94–96](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L94-L96)). `gridFs.store(in, …)` reads the stream and writes 255 KB chunks.
`try (InputStream in = …)` makes sure the stream is closed even if something fails.

**[9] Delete code** ([line 99](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L99)). A random code like `K7QM-29XD-HP4R`. Only its **hash** is saved ([line 101](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L101)).

**[10] Insert the link** ([line 114–125](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L114-L125)). A new random code is made. If MongoDB says "this code already exists"
(`DuplicateKeyException`, from the unique index), try again with a new code, up to 5 times.

**Rollback** ([line 104–111](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L104-L111)). If step 8, 9 or 10 throws, the `catch` deletes the stored bytes (if any)
and releases the reserved space, then re-throws the error. No space or bytes are lost. Full story: [07](07-reliability.md).

**[11] Response** ([line 54–56](../backend/src/main/java/com/example/fileshare/share/ShareController.java#L54-L56)):

```http
HTTP/1.1 201 Created
Location: /api/files/aB3xK9mQ2z
Content-Type: application/json

{
  "code": "aB3xK9mQ2z",
  "url": "http://localhost:3000/f/aB3xK9mQ2z",
  "deleteCode": "K7QM-29XD-HP4R",
  "name": "cv.pdf",
  "size": 734003,
  "type": "application/pdf",
  "expiresAt": "2026-12-01T10:15:00Z",
  "maxDownloads": 5
}
```

- **201 Created** (not 200) is the correct code when something new was created. `Location` says where it lives.
- `url` points to the **frontend page** (`/f/…`), not the raw download. The friend sees a nice page first.
- **This is the only response that ever contains `deleteCode`.** The server can't show it again because it only has the hash.

---

## 2. Info: `GET /api/files/{code}`

The download page calls this to show "cv.pdf · 717 KB · 23 hours left · 3 downloads left".

```
ShareController.info (line 59)
   └─ ShareService.info (line 129)
        ├─ findByCode           ── not found ──▶ 404
        ├─ share.isOpenAt(now)  ── false ──────▶ 410
        └─ return share
   └─ ShareInfoResponse.from(share, now)  ──▶ 200
```

```json
{
  "name": "cv.pdf",
  "size": 734003,
  "type": "application/pdf",
  "createdAt": "2026-11-30T10:15:00Z",
  "expiresAt": "2026-12-01T10:15:00Z",
  "secondsLeft": 86100,
  "maxDownloads": 5,
  "downloadsLeft": 3
}
```

- **It never changes anything.** Calling it 100 times doesn't use up downloads. A `GET` should be *safe* (no side effects).
- **`secondsLeft` is computed by the server** ([ShareInfoResponse.java:14](../backend/src/main/java/com/example/fileshare/share/dto/ShareInfoResponse.java#L14)).
  If the visitor's computer clock is wrong, the countdown is still right.
- No IDs and no hashes in the response. Only what the page needs.

---

## 3. Download: `GET /api/files/{code}/download`

```
ShareController.download (line 64)
   └─ ShareService.download (line 139)
        ├─[1] findByCode                         ── not found ──▶ 404
        ├─[2] ATOMIC: "count +1, but only if ACTIVE and not expired and count < max"
        │                                        ── no match ───▶ 410
        ├─[3] was that the last download? → mark EXPIRED (bytes stay for now)
        └─[4] find the bytes in GridFS            ── missing ────▶ 410
   └─[5] stream the bytes with safe headers ──▶ 200
```

**[1]** Load the link ([line 140](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L140)).

**[2] Count it in one atomic step** ([line 146–156](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L146-L156)). This is the heart of the project:

```java
Criteria stillOpen = where("_id").is(current.getId())
        .and("status").is(ShareStatus.ACTIVE)   // not deleted or closed
        .and("expiresAt").gt(now);              // time left
if (current.getMaxDownloads() != null) {
    stillOpen = stillOpen.and("downloadCount").lt(current.getMaxDownloads());  // a download left
}
Share claimed = mongo.findAndModify(query(stillOpen), new Update().inc("downloadCount", 1), ...returnNew(true)...);
```

In plain words: *"MongoDB, find this link **only if** it is active, not expired and under its limit. If you find it,
add 1 to the count and give me the new version. Do both as one action."* If two people click the last download at the
same moment, MongoDB lets **exactly one** match. The other gets `null` → 410. Full explanation: [06](06-concurrency.md).

> **Note:** because the expiry check is **inside** this query, an expired link can't be downloaded even if the
> cleanup job hasn't run yet. Cleanup is for **freeing space**, not for correctness.

**[3] Last download** ([line 162–169](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L162-L169)). If the count just reached the max, the status becomes `EXPIRED`.
The bytes are **not** deleted yet, because this person is still downloading them. The next cleanup run deletes them.

**[4] Find the bytes** ([line 171–175](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L171-L175)).

**[5] Stream with safe headers** ([ShareController.java:70–90](../backend/src/main/java/com/example/fileshare/share/ShareController.java#L70-L90)):

```java
StreamingResponseBody body = out -> {
    try (InputStream in = download.content().getInputStream()) {
        in.transferTo(out);   // copy GridFS → network in small pieces
    }
};
```

The method returns **before** the bytes are sent. Spring then runs this code and copies the file to the network
piece by piece. A 100 MB file never sits in memory.

| Header | Value | Why |
|---|---|---|
| `Content-Type` | the type Tika detected | Never what the uploader's browser claimed |
| `Content-Length` | `sizeBytes` | The browser can show a progress bar |
| `Content-Disposition` | `attachment; filename="cv.pdf"` | "Save it, don't open it in the browser" |
| `X-Content-Type-Options` | `nosniff` | The browser must not guess a different type |
| `Content-Security-Policy` | `sandbox` | Even if opened, run no scripts |
| `Cache-Control` | `no-store` | Don't keep copies in caches. The link may have a download limit. |

Security reasons for each are in [05](05-security.md).

---

## 4. Delete: `DELETE /api/files/{code}`

The uploader sends the secret code in a **header**: `X-Delete-Code: K7QM-29XD-HP4R`.

```
ShareController.delete (line 93)  ── header missing ──▶ 400
   └─ ShareService.delete (line 180)
        ├─ findByCode                                   ── not found ──▶ 404
        ├─ deleteCodes.matches(code, hash)              ── wrong ──────▶ 403
        ├─ ATOMIC: "set DELETED, only if still ACTIVE"  ── not active ─▶ 410
        └─ removeBytes(closed): delete bytes now, release space
   └─ 204 No Content
```

- **Why a header and not `?deleteCode=…` in the URL?** URLs end up in server logs, browser history and proxies.
  Headers usually don't. Secrets don't go in URLs.
- **The atomic step** ([line 185–189](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L185-L189)) makes sure delete and expiry can't both "win".
- **Bytes are deleted right away** here ([line 193](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L193)). The uploader asked for it.
- **204 No Content:** it worked, and there's nothing to send back.

---

## 5. Cleanup: no HTTP request at all

[CleanupJob.java](../backend/src/main/java/com/example/fileshare/share/CleanupJob.java) calls `ShareService.cleanup()` 30 s after start, then **10 minutes after each run finishes**.

[ShareService.cleanup](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L198-L233) does 3 steps:

| Step | What | Code |
|---|---|---|
| 1 | Mark every `ACTIVE` link whose `expiresAt <= now` as `EXPIRED` (one `updateMulti`) | line 203–206 |
| 2 | For every closed link that still has `gridFsId`: delete its bytes, release its space | line 210–216 |
| 3 | **Orphans:** files in GridFS older than 1 hour that **no** link points to → delete + release | line 221–230 |

If anything happened, it logs: `Cleanup: 2 links expired, 3 files deleted, 0 orphan files deleted`.
Orphans and why they can exist: [07](07-reliability.md).

---

## Error table

Every error the API can return, from [GlobalExceptionHandler.java](../backend/src/main/java/com/example/fileshare/common/GlobalExceptionHandler.java):

| Status | Title | Exception | When |
|---|---|---|---|
| **400** Bad Request | Invalid upload | `BadUploadException` | Empty file, bad `expiry`, bad `maxDownloads` |
| **400** Bad Request | Missing input | `MissingServletRequestPartException` etc. | No `file` part, no `X-Delete-Code` header |
| **403** Forbidden | Wrong delete code | `WrongDeleteCodeException` | Delete code doesn't match |
| **404** Not Found | Link not found | `ShareNotFoundException` | Code never existed, or tombstone already removed |
| **410** Gone | Link expired | `ShareGoneException` | Expired, used up, or deleted |
| **413** Content Too Large | File too large | `FileTooLargeException`, `MaxUploadSizeExceededException` | File > 100 MB |
| **415** Unsupported Media Type | File type not allowed | `FileRejectedException` | Bad extension, or content doesn't match the name |
| **507** Insufficient Storage | Storage is full | `StorageFullException` | Total would go over 400 MB |

**404 vs 410:** 404 = "I don't know this link". 410 = "I know it, it existed, but it's over". Clearer for the user.

**403 vs 401:** 401 means "you are not logged in". 403 means "I know what you're asking, and the answer is no". There's no login here, so a wrong secret is 403.

---

## Break it

1. In `upload`, move `quota.reserve(size)` to **after** `gridFs.store(...)`. Think (don't run): if the quota is full, what was wasted? What if two uploads run at once?
2. In the controller's `info`, use `Instant.now()` instead of `clock.instant()`. It still works. So why use the `Clock`? (Answer in [08](08-testing-with-postman.md), the testing section.)
3. Remove `.contentLength(...)` from `download`. Download a big file in a browser. Is the progress bar gone?

---

## Checkpoint

1. Why are `expiry` and `maxDownloads` checked before the file type?
2. The file size is checked twice. Where, and why?
3. Why is space reserved **before** storing the bytes?
4. Why does the upload response return `201` and a `Location` header?
5. Why can the server never show the delete code again?
6. A link expired 2 minutes ago and cleanup hasn't run. Can someone still download it? Why?
7. After the last allowed download, why aren't the bytes deleted right away?
8. Why is the delete code sent in a header and not in the URL?
9. What does `DELETE` return for a link that **expired by time** 2 minutes ago, before cleanup ran? (Hard: read the query on line 186.)

<details>
<summary>Answers</summary>

1. Cheap checks first. Parsing two short strings costs nothing; reading the file costs I/O.
2. Spring's multipart limit (before the controller) and `ShareService.upload` line 80. Defense in depth: the rule holds even if one setting changes.
3. So two uploads at once can't both fit into the last free space, and so no bytes are stored when there's no room.
4. 201 means "something new was created". `Location` tells the client where the new thing lives.
5. Only the SHA-256 hash is stored, and a hash can't be turned back into the code.
6. No. The download query itself requires `expiresAt > now`, so it matches nothing → 410.
7. The person who made the last download is still receiving those bytes. The next cleanup run deletes them.
8. URLs get saved in logs, browser history and proxies. Headers usually don't.
9. **204**. The delete query only checks `status = ACTIVE`, and the status is still `ACTIVE` in the database until cleanup runs. The bytes are freed at once. (Harmless, and a good detail to bring up in an interview: *status in the DB* vs *time-based state*.)

</details>

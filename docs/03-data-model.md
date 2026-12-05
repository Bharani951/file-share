# 03 · The data: what is stored in MongoDB, and why

**Goal:** you can draw the database from memory, explain every field of a link,
explain why the file bytes are stored separately, and explain each index.

---

## 1. Three places data lives

All in one database called `fileshare`:

```
 fileshare (database)
 │
 ├── shares          one document per link: name, size, expiry, counts, status ...
 │                   (defined by Share.java)
 │
 ├── fs.files        GridFS: one document per stored file (name, length, upload date)
 ├── fs.chunks       GridFS: the actual bytes, cut into pieces of 255 KB
 │
 └── storage         ONE document: { _id: "usage", usedBytes: 212000000 }
                     (the total-storage counter, used by StorageQuota.java)
```

How they connect:

```
  shares                             fs.files                         fs.chunks
 ┌─────────────────────────┐        ┌────────────────────────┐       ┌──────────────────────────┐
 │ code: "aB3xK9mQ2z"      │        │ _id: 6750…a1           │◀──────│ files_id: 6750…a1, n: 0  │
 │ originalName: "cv.pdf"  │        │ filename: "cv.pdf"     │       │ data: <255 KB of bytes>  │
 │ gridFsId: 6750…a1 ──────┼───────▶│ length: 734003         │◀──────│ files_id: 6750…a1, n: 1  │
 │ status: "ACTIVE"        │        │ uploadDate: …          │       │ data: <255 KB of bytes>  │
 │ ...                     │        └────────────────────────┘◀──────│ files_id: 6750…a1, n: 2  │
 └─────────────────────────┘                                         │ data: <the rest>         │
                                                                     └──────────────────────────┘
```

---

## 2. One link document, field by field

A real document in `shares` looks like this (you can see your own with `mongosh`, section 8):

```json
{
  "_id": "6750f1c2a8b3e45d12345678",
  "code": "aB3xK9mQ2z",
  "originalName": "cv.pdf",
  "sizeBytes": 734003,
  "contentType": "application/pdf",
  "gridFsId": ObjectId("6750f1c2a8b3e45d12345679"),
  "deleteCodeHash": "9f2c…e81a",
  "createdAt": ISODate("2026-11-30T10:15:00Z"),
  "expiresAt": ISODate("2026-12-01T10:15:00Z"),
  "maxDownloads": 5,
  "downloadCount": 2,
  "status": "ACTIVE",
  "_class": "com.example.fileshare.share.Share"
}
```

Compare with [Share.java](../backend/src/main/java/com/example/fileshare/share/Share.java):

| Field | Type | Meaning | Why it's designed this way |
|---|---|---|---|
| `id` (`_id`) | String | MongoDB's internal ID | Used inside the server only. **Never shown to users.** |
| `code` | String | The public 10-character code in the link | Random, so nobody can guess links. **Unique index.** |
| `originalName` | String | The file name, after cleaning | Cleaned by `FileNames.clean` ([05](05-security.md)) |
| `sizeBytes` | long | File size | Needed to release quota when deleted, and for the `Content-Length` header |
| `contentType` | String | The **real** type, detected by Tika | Never what the browser claimed ([05](05-security.md)) |
| `gridFsId` | ObjectId | Points to the bytes in GridFS | Set to **missing** after the bytes are deleted, so "does this link still have bytes?" is one check |
| `deleteCodeHash` | String | SHA-256 hash of the delete code | The real code is **never** stored ([05](05-security.md)) |
| `createdAt` | Instant | Upload time | Shown on the download page |
| `expiresAt` | Instant | When the link stops working | Computed once at upload: `now + 1h/1d/7d` |
| `maxDownloads` | Integer | 1, 5, or `null` | `null` means unlimited. That's why it's `Integer` (can be null), not `int` |
| `downloadCount` | int | Downloads so far | Increased **atomically** ([06](06-concurrency.md)) |
| `status` | enum | `ACTIVE` / `EXPIRED` / `DELETED` | Stored as text |
| `closedAt` | Instant | When it stopped being active | `null` while active. Drives the TTL index |
| `_class` | String | Added by Spring Data | Tells Spring which Java class to rebuild. You can ignore it. |

**Two helper methods on `Share`:**
- [`isOpenAt(moment)`](../backend/src/main/java/com/example/fileshare/share/Share.java#L83-L87): true only if status is ACTIVE **and** time is left **and** a download is left. Used by `info`.
- [`downloadsLeft()`](../backend/src/main/java/com/example/fileshare/share/Share.java#L78-L80): `max - count`, or `null` for unlimited. Used in the info response.

---

## 3. Why the bytes are NOT inside the link document

Three reasons:

1. **MongoDB's hard limit: one document can be at most 16 MB.** Files here can be up to 100 MB.
2. **Memory.** Reading a document loads the whole thing into memory. With 100 MB inside, every `findByCode`
   (even just to show the name) would load 100 MB. With 50 users at once, that's 5 GB.
3. **Streaming.** GridFS stores the file as many small chunks, so the server can read and send it
   piece by piece. A 100 MB file never sits in memory all at once.

**GridFS** is a standard way to store big files in MongoDB: `fs.files` holds information about the file,
`fs.chunks` holds the bytes in pieces of 255 KB. `GridFsTemplate` does the cutting and re-assembling for you.

> **Production note:** real systems put bytes in object storage (S3 etc.) and keep only details in the database.
> GridFS is a good simplification for a project. See [09](09-interview-prep.md).

---

## 4. The storage counter (`storage` collection)

[StorageQuota.java](../backend/src/main/java/com/example/fileshare/share/StorageQuota.java) keeps **one** document:

```json
{ "_id": "usage", "usedBytes": 212000000 }
```

**Why a counter, and not "add up `sizeBytes` of all active links"?**
1. **Race condition:** two uploads at the same moment could both add up "350 MB used", both decide "mine fits",
   and together go over 400 MB. With one counter, MongoDB can **check and add in one atomic step**. Full story in [06](06-concurrency.md).
2. **Speed:** adding up thousands of documents on every upload is slow. Reading one counter is instant.

**The cost:** the counter must be kept correct. Every place that stores bytes `reserve`s, and every place that deletes bytes `release`s.
If you forget one, the counter drifts. ([07](07-reliability.md) discusses this.)

---

## 5. Indexes: what they are and why each one exists

**An index is like the index at the back of a book.** Without it, to find "GridFS" you read every page.
With it, you jump straight to page 214. Without an index, MongoDB checks **every document** (a *collection scan*).

Indexes are created at startup because of `spring.data.mongodb.auto-index-creation=true` in
[application.properties](../backend/src/main/resources/application.properties#L7).

| Index | Declared at | Which query needs it | Extra job |
|---|---|---|---|
| `_id` | automatic | find by internal ID (all the atomic updates use it) | — |
| `code` (unique) | [Share.java:24](../backend/src/main/java/com/example/fileshare/share/Share.java#L24) | `findByCode`: every info, download, delete | **Refuses duplicate codes**, so two links can never share a code |
| `gridFsId` | [Share.java:31](../backend/src/main/java/com/example/fileshare/share/Share.java#L31) | Orphan check: "does any link point to this file?" | — |
| `status + expiresAt` (compound) | [Share.java:15](../backend/src/main/java/com/example/fileshare/share/Share.java#L15) | Cleanup: `status = ACTIVE AND expiresAt <= now` | — |
| `closedAt` (TTL, 7 days) | [Share.java:41](../backend/src/main/java/com/example/fileshare/share/Share.java#L41) | (none) | MongoDB **deletes** the document 7 days after `closedAt` |

**Why `status` first in the compound index?** The cleanup query asks for an **exact** status (`= ACTIVE`) and a **range** of
expiry (`<= now`). Rule of thumb: in a compound index, put **equality** fields first, then **range** fields.
MongoDB jumps to the ACTIVE section, then reads expiry dates in order and stops at "now".

**Indexes aren't free.** Each one slows down writes a little and uses memory. So you add an index only when a real query needs it.
Every index here is linked to a query in the code.

---

## 6. A link's life

```
                 upload()
                    │
                    ▼
            ┌───────────────┐
            │    ACTIVE     │  gridFsId = set, closedAt = null
            └───┬───────┬───┘
                │       │
  last download │       │ uploader sends the correct delete code
  OR time runs  │       │
  out (cleanup) │       │
                ▼       ▼
          ┌─────────┐ ┌─────────┐
          │ EXPIRED │ │ DELETED │  closedAt = set
          └────┬────┘ └────┬────┘
               │           │   bytes deleted (delete: right away; expired: by the next cleanup run)
               ▼           ▼   → gridFsId removed, quota released
          ┌─────────────────────┐
          │      TOMBSTONE      │  the document stays, without bytes, so the link answers 410
          └──────────┬──────────┘
                     │  7 days after closedAt
                     ▼
         MongoDB's TTL deletes the document → the link now answers 404
```

| State | `status` | `gridFsId` | `closedAt` | `GET /api/files/{code}` |
|---|---|---|---|---|
| Active | `ACTIVE` | set | `null` | 200 |
| Just closed | `EXPIRED`/`DELETED` | set (for a few minutes, until cleanup) | set | 410 |
| Tombstone | `EXPIRED`/`DELETED` | missing | set | 410 |
| Gone | (no document) | — | — | 404 |

### Tombstones and the TTL index

- **Why keep a document with no file?** So a friend who opens an old link sees **"this link expired"** (410)
  instead of **"this link never existed"** (404). Better message, and it shows the link wasn't a typo.
- **Why delete it after 7 days?** Otherwise the `shares` collection grows forever.
- **How:** `@Indexed(expireAfterSeconds = TOMBSTONE_SECONDS)` on `closedAt`. A background task inside MongoDB
  checks about once a minute and deletes documents whose `closedAt + 7 days` has passed.
  Documents where `closedAt` is `null` (active links) are never touched by it.
- **Nice detail:** your Java code never deletes link documents. MongoDB does it by itself.

---

## 7. Only allowed input values: `ExpiryOption` and `DownloadLimit`

The upload form sends text. The code accepts **only** a fixed list:

| Field | Allowed values | Code | Anything else |
|---|---|---|---|
| `expiry` | `1h`, `1d`, `7d` | [ExpiryOption.java](../backend/src/main/java/com/example/fileshare/share/ExpiryOption.java) | 400 "expiry must be 1h, 1d or 7d" |
| `maxDownloads` | `1`, `5`, `unlimited` | [DownloadLimit.java](../backend/src/main/java/com/example/fileshare/share/DownloadLimit.java) | 400 "maxDownloads must be 1, 5 or unlimited" |

**Why a fixed list instead of "any number of hours"?** An **allowlist** is the safest input validation.
Nobody can send `expiry=99999h` and keep files forever, or `maxDownloads=-1`.

---

## 8. Look at the data yourself

With MongoDB running (see [08](08-testing-with-postman.md)):

```powershell
docker exec -it fileshare-mongo mongosh fileshare
```

Then type, one line at a time:

```js
db.shares.find()                      // all links
db.shares.find({ status: "ACTIVE" })  // only active links
db.storage.find()                     // the usage counter
db.fs.files.find()                    // stored files
db.fs.chunks.countDocuments()         // how many 255 KB pieces
db.shares.getIndexes()                // the indexes from section 5
db.shares.find({ code: "PUT_A_CODE_HERE" }).explain("executionStats").executionStats.totalDocsExamined
                                      // 1 = the index was used; no full scan
exit
```

Or install **MongoDB Compass** (a free app with a GUI) and connect to `mongodb://localhost:27017`.

**Try it:** upload a file, then watch `downloadCount` go up in `db.shares.find()` after each download.
Delete the link and watch `gridFsId` disappear and `closedAt` appear.

---

## Break it

1. Upload a file. In mongosh, check `db.storage.find()`. Upload another and check again. Delete one with its delete code and check again.
   Did `usedBytes` go up and down by exactly the file sizes?
2. Upload 3–4 files. In mongosh, drop the code index: `db.shares.dropIndex({ code: 1 })`. Run the `explain(...)` line from section 8:
   `totalDocsExamined` is now the number of **all** links, a full scan. Restart the backend. Spring creates the index again
   (`auto-index-creation=true`). Run `explain` again and you get `1`.

---

## Checkpoint

1. Name the 4 collections and what each holds.
2. Give two reasons file bytes are not stored inside the link document.
3. Why is `maxDownloads` an `Integer` and not an `int`?
4. Why does the project keep a `usedBytes` counter instead of adding up file sizes?
5. Which index makes `findByCode` fast, and what is its second job?
6. Why does the compound index have `status` first and `expiresAt` second?
7. A link was deleted 3 days ago. What does `GET /api/files/{code}` return? And 10 days ago?
8. Who deletes old link documents: your Java code or MongoDB?

<details>
<summary>Answers</summary>

1. `shares` (link details), `fs.files` (file information), `fs.chunks` (file bytes in 255 KB pieces), `storage` (the one usage counter).
2. The 16 MB document limit; loading 100 MB into memory on every lookup; streaming needs chunks.
3. Because `null` means "unlimited", and an `int` can't be `null`.
4. Adding up then comparing is a race condition (two uploads both see space). A single counter can be checked and increased atomically. It's also faster.
5. The unique index on `code`. It also refuses duplicate codes, so two links can never share a code.
6. Equality fields first, range fields second. MongoDB jumps to `ACTIVE`, then reads expiry dates in order.
7. 3 days: **410** (tombstone still there). 10 days: **404** (the TTL index deleted the document after 7 days).
8. MongoDB, through the TTL index on `closedAt`.

</details>

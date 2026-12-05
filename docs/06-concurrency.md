# 06 · Concurrency: race conditions and atomic updates

**Goal:** you can explain what a race condition is, draw one on paper, explain how `findAndModify` prevents it,
and point to **every** place in this project that does this. This is the part that makes the project look
"senior", so take your time here.

---

## 1. Many requests at the same time

Tomcat (the web server inside Spring Boot) has a pool of **threads**, about 200 by default.
Every request runs on its own thread, **at the same time** as the others.

```
 Request A (thread 1) ──▶ ShareService.download("aB3x…")  ┐
 Request B (thread 2) ──▶ ShareService.download("aB3x…")  ├── the SAME ShareService object, running in parallel
 Request C (thread 3) ──▶ ShareService.upload(...)        ┘
```

Remember from [02](02-spring-boot-basics.md): there's only **one** `ShareService` and one database.
So two requests can read and change the **same data** at the same moment.

---

## 2. What a race condition is

> A **race condition** is a bug where the result depends on **which request happens to be faster**.

The most common shape is **check-then-act**:

```
1. READ   the current value          (check)
2. DECIDE in Java if it's allowed
3. WRITE  the new value              (act)
```

Each step is correct by itself. The bug lives in the **gap** between step 1 and step 3.

### Example: the last download

A link allows 5 downloads. 4 are used. Two friends click "download" at the same moment.
Imagine the **naive** code:

```java
Share s = repository.findByCode(code).get();          // 1. read
if (s.getDownloadCount() < s.getMaxDownloads()) {     // 2. decide
    s.setDownloadCount(s.getDownloadCount() + 1);     // 3. write
    repository.save(s);
    // ...send the file
}
```

```
time   Friend A (thread 1)                 Friend B (thread 2)              downloadCount in DB
 1     read: count = 4                                                        4
 2                                         read: count = 4  ← A hasn't saved  4
 3     4 < 5 → allowed                                                        4
 4                                         4 < 5 → allowed                    4
 5     save count = 5, send file                                              5
 6                                         save count = 5, send file          5   ← should be 6!
```

**Two bugs at once:**
1. **6 downloads** happened on a link limited to 5.
2. A **lost update**: two downloads, but the count only went up by 1.

This bug is **rare and random**. It may never show up when you test alone, then appear in production under load.
That's what makes race conditions dangerous.

---

## 3. The fix: check and change in ONE atomic step

**Atomic** = "can't be split". Nobody can get in between.

MongoDB guarantees that **one update on one document is atomic**. So instead of read → decide → write in Java,
you send the **condition and the change together** to MongoDB:

```java
Share claimed = mongo.findAndModify(
        query(where("_id").is(id)
                .and("status").is(ACTIVE)
                .and("expiresAt").gt(now)
                .and("downloadCount").lt(maxDownloads)),   // the CONDITION
        new Update().inc("downloadCount", 1),               // the CHANGE
        FindAndModifyOptions.options().returnNew(true),     // give me the document AFTER the change
        Share.class);
// claimed == null  → the condition didn't match → someone else got the last download → 410
```

`findAndModify` means *"find a document matching this query and, in the same action, apply this update."*

```
time   Friend A                                   Friend B                              DB count
 1     findAndModify(count < 5 → +1)                                                     4
       MongoDB: matches (4 < 5), sets 5, returns it                                      5
 2                                                findAndModify(count < 5 → +1)          5
                                                  MongoDB: 5 < 5 is false → returns null
 3     → 200, sends the file                      → 410 Gone                             5 ✓
```

MongoDB handles the two updates on that document **one after the other**. There's no gap anymore.

### `$inc` vs "read, add 1, save"

`new Update().inc("downloadCount", 1)` tells MongoDB "add 1 to whatever the value is **right now**".
Java never sees the old value, so it can't be stale. Two `$inc`s always add 2. **No lost updates.**

---

## 4. Every place this project prevents a race

| # | Race | Without protection | Protection | Code |
|---|---|---|---|---|
| 1 | Two uploads fill the last free space | Total goes over 400 MB | Conditional `$inc` on one counter | [StorageQuota.java:41–46](../backend/src/main/java/com/example/fileshare/share/StorageQuota.java#L41-L46) |
| 2 | Two people take the last download | Limit exceeded, count lost | Conditional `$inc` on `downloadCount` | [ShareService.java:146–156](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L146-L156) |
| 3 | Delete and "last download closes it" at once | `DELETED` overwritten by `EXPIRED` (or the other way) | Both updates require `status = ACTIVE` | [line 165–168](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L165-L168), [line 185–189](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L185-L189) |
| 4 | Delete and cleanup free the same bytes at once | Space released **twice**, so the counter drifts down | Atomic "take the `gridFsId`": only one caller wins | [line 244–250](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L244-L250) |
| 5 | Two uploads get the same random code | Two files behind one link | Unique index + retry | [Share.java:24](../backend/src/main/java/com/example/fileshare/share/Share.java#L24), [ShareService.java:114–125](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L114-L125) |
| 6 | Two cleanup runs at once | Duplicate work, confusing logs | `fixedDelay`: the next run starts only after the last one ends | [CleanupJob.java:24](../backend/src/main/java/com/example/fileshare/share/CleanupJob.java#L24) |

Let's look at the tricky ones.

### Race 1: the storage quota

```java
// "Add the bytes, but ONLY IF usedBytes + bytes <= limit", as one atomic operation.
mongo.findAndModify(
        query(where("_id").is("usage").and("usedBytes").lte(limitBytes - bytes)),
        new Update().inc("usedBytes", bytes), ...);
```

`usedBytes <= limit − bytes` is the same as `usedBytes + bytes <= limit`, written so MongoDB can compare a field with a fixed number.
Limit 400 MB, used 390 MB, new file 40 MB: is 390 ≤ 360? No → no match → `null` → `StorageFullException` → 507.

### Race 4: freeing bytes exactly once ([removeBytes](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L239-L255))

A user deletes their link **while** the cleanup job is also processing it. Both call `removeBytes`.

```java
Share before = mongo.findAndModify(
        query(where("_id").is(share.getId()).and("gridFsId").is(share.getGridFsId())),  // only if the id is STILL there
        new Update().unset("gridFsId"),                                                 // take it away
        Share.class);                                         // (no returnNew → returns the document as it WAS)
if (before == null) return false;   // someone else already took it → do nothing
gridFs.delete(...);                 // only the winner gets here
quota.release(before.getSizeBytes());
```

Think of `gridFsId` as a **ticket**. The first caller grabs the ticket atomically. The second finds no ticket and leaves.
So the space is released **exactly once**. Without this, `usedBytes` would go down twice for one file, and the quota would slowly allow more than 400 MB.

### Race 2, a subtle detail

```java
Share current = repository.findByCode(code)...;            // a normal read
if (current.getMaxDownloads() != null) {
    stillOpen = stillOpen.and("downloadCount").lt(current.getMaxDownloads());
}
```

Isn't reading `maxDownloads` first a check-then-act? **No.** `maxDownloads` **never changes** after upload, so it can't be stale.
Everything that **can** change (status, count) is checked inside the atomic query. The code comment on
[line 144–145](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L144-L145) says exactly this.

> **Rule:** reading first is fine for values that never change. Values that **can** change must be checked inside the atomic operation.

### Race 5: unique codes

Naive: "generate a code → check it doesn't exist → insert". That's check-then-act again: two uploads could check the same new code at the same moment.
Instead: just **insert**. The **unique index** makes MongoDB refuse the second one (`DuplicateKeyException`), and the code tries a new code.
The database enforces the rule, so it can't be raced.

---

## 5. Why not use Java's `synchronized` or locks?

```java
public synchronized Download download(String code) { ... }   // why not this?
```

1. **It works only inside one JVM.** Run 2 copies of the backend behind a load balancer (normal in production),
   and each has its own lock. The race is back. The database is the only thing all copies share, so the protection belongs there.
2. **It's slow.** It makes **all** downloads of **all** files wait in one line, even for different files.
   MongoDB's atomicity is per document, so different links don't block each other.

---

## 6. Why not use a database transaction?

Transactions (several changes that all succeed or all fail) exist in MongoDB, but:
- They need a **replica set**. The single MongoDB in `compose.yaml` doesn't support them.
- A single-document atomic operation is **simpler and faster**, and every race here is about **one** document
  (one link, or the one counter).

> **Design lesson:** if you put the data that must change together **in one document**, single-document atomicity is enough.
> That's one reason the counter is one document and each link is one document.

---

## 7. See it with your own eyes

### Part A: the correct code

1. Start the backend ([08](08-testing-with-postman.md)).
2. Upload a file with `maxDownloads = 5` and copy its `code`.
3. In PowerShell 7, fire **20 downloads at the same moment**:

```powershell
$code = "PUT_THE_CODE_HERE"
1..20 | ForEach-Object -Parallel {
    $c = $using:code
    curl.exe -s -o NUL -w "%{http_code}`n" "http://localhost:8080/api/files/$c/download"
} -ThrottleLimit 20 | Group-Object | Select-Object Name, Count
```

Expected:

```
Name Count
---- -----
200      5
410     15
```

Exactly 5 succeed, every time. Run `db.shares.find({ code: "…" })` in mongosh: `downloadCount: 5`.

### Part B: break it (then undo with `git checkout -- <file>`)

In [ShareService.download](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L146-L160), replace everything from
`Criteria stillOpen = …` down to the closing `}` of `if (claimed == null) {…}` with this **naive** version:

```java
// NAIVE, BROKEN ON PURPOSE: read → decide → write
if (!current.isOpenAt(now)) {
    throw new ShareGoneException(code);
}
mongo.updateFirst(query(where("_id").is(current.getId())),
        new Update().set("downloadCount", current.getDownloadCount() + 1), Share.class);
Share claimed = current;
```

Restart, upload a new file with `maxDownloads = 5`, and run the same 20 parallel downloads.
You'll likely see **more than 5** `200`s, and in mongosh a `downloadCount` that is **lower** than the number of successful downloads
(lost updates). Run it a few times; races are random.

Then undo the change: `git checkout -- backend/src/main/java/com/example/fileshare/share/ShareService.java`.

---

## Checkpoint

1. Define a race condition in one sentence.
2. What is "check-then-act", and where is the gap?
3. What does `findAndModify` do that "find, then save" doesn't?
4. Why does `$inc` prevent lost updates?
5. What does `removeBytes` protect against, and how?
6. Why is reading `maxDownloads` before the atomic update safe?
7. Why not just put `synchronized` on `download`? Give two reasons.
8. Why doesn't this project need transactions?
9. How does the unique index on `code` prevent a race?

<details>
<summary>Answers</summary>

1. A bug where the result depends on which of several simultaneous operations happens first.
2. Read a value, decide in code, then write. The gap is between the read and the write; another request can change the data in between.
3. It checks the condition and applies the change as **one atomic operation** inside the database. Nobody can change the document in between.
4. MongoDB adds to the **current** value at the moment of the update. The application never writes back an old value it read earlier.
5. Releasing the same file's space twice (when delete and cleanup run at once). It atomically removes `gridFsId` only if it's still there. Only one caller succeeds; the other gets `null` and does nothing.
6. `maxDownloads` never changes after upload, so the value read can't be outdated. Everything that can change is checked inside the atomic query.
7. (a) It only works within one JVM; with 2+ backend instances the race returns. (b) It makes every download wait in one line, even for different files.
8. Every race involves a single document (one link or the one counter), and MongoDB guarantees single-document atomicity. Also, transactions need a replica set.
9. Instead of "check if the code exists, then insert" (raceable), it just inserts. The database itself refuses a duplicate, and the code retries with a new one.

</details>

# 07 · Reliability: what happens when things fail halfway

**Goal:** for every step of an upload, you can say what happens if it fails there, including a power cut.
You can explain *compensating actions*, *orphans*, *idempotency*, and why the steps are in this order.

> Beginners ask *"does it work?"* Seniors ask *"how does it **fail**?"*

---

## 1. The problem: an upload touches 3 things

An upload changes three separate things, and **there's no transaction around them** (see [06](06-concurrency.md#6-why-not-use-a-database-transaction)):

```
 (a) storage counter      usedBytes += size          StorageQuota.reserve
 (b) GridFS               the file's bytes            gridFs.store
 (c) shares               the link document           repository.insert
```

If (a) and (b) succeed and (c) fails, you'd have space used and bytes stored, but no link pointing to them.
Space would leak forever.

---

## 2. Failure while running: the rollback (compensating action)

[ShareService.upload](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L89-L111):

```java
quota.reserve(size);                       // (a)
ObjectId fileId = null;
try {
    fileId = gridFs.store(in, name, type); // (b)
    ...
    Share share = insertWithNewCode(...);  // (c)
    return new Uploaded(share, deleteCode);
} catch (IOException | RuntimeException e) {
    if (fileId != null) {
        gridFs.delete(query(where("_id").is(fileId)));   // undo (b)
    }
    quota.release(size);                                 // undo (a)
    throw e;                                             // still report the error
}
```

A **compensating action** is "since I can't roll back automatically, I **do the opposite** of what I did".
Each step that succeeded gets undone, in reverse order.

| Fails at… | State before undo | Undo does | End state |
|---|---|---|---|
| Any check before `reserve` | nothing changed | nothing needed | clean |
| `reserve` (full) | nothing changed | nothing needed → 507 | clean |
| `gridFs.store` | space reserved, `fileId == null` | release space | clean |
| `insertWithNewCode` | space reserved, bytes stored | delete bytes, release space | clean |

**Why `fileId = null` first?** So the `catch` knows whether step (b) got that far. If it's still `null`, there are no bytes to delete.

**Why `throw e` at the end?** The undo cleans up, but the request still **failed**. The error must still reach the user.

---

## 3. Failure the code can't catch: power cut, crash, `kill -9`

If the process **dies** between (b) and (c), the `catch` block never runs. Now:
- the bytes are in GridFS, but no link points to them → an **orphan**
- the space is still reserved

**The cleanup job repairs this** ([ShareService.java:218–230](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L218-L230)):

```java
Date cutoff = Date.from(now.minus(app.orphanAge()));                      // 1 hour ago
List<GridFSFile> oldFiles = gridFs.find(query(where("uploadDate").lt(cutoff)))...;
for (GridFSFile file : oldFiles) {
    boolean referenced = mongo.exists(query(where("gridFsId").is(file.getObjectId())), Share.class);
    if (!referenced) {
        gridFs.delete(...);              // remove the orphan
        quota.release(file.getLength()); // give the space back
    }
}
```

**Why only files older than 1 hour?** An upload **in progress right now** also has bytes and no link yet (step (c) hasn't run).
Without the age limit, cleanup could delete a file a second before its link is inserted. One hour is far longer than any upload takes.

---

## 4. The order of steps is a design decision

Why **reserve → store bytes → insert link**, and not another order?

> **Rule:** create the thing that can be **cleaned up** first. Create the thing **users can see** last.

| Leftover after a crash | Is it harmful? | Can it be repaired? |
|---|---|---|
| Bytes without a link (**orphan**) | No. Nobody can reach them. | Yes, the cleanup finds and deletes them. |
| A link without bytes | **Yes.** A user gets a link that's broken. | Hard. The file is gone. |

So the link document is always written **last**. If it exists, its bytes exist.

The same idea in `removeBytes` ([line 239–255](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L239-L255)), in reverse:

```
1. take gridFsId off the link   (the link now says "no bytes")
2. delete the bytes
3. release the space
```

A crash after step 1 leaves bytes nobody points to: an orphan, which the cleanup repairs. A crash can never leave a link pointing to bytes that are gone.

---

## 5. The cleanup job is idempotent

**Idempotent** = running it twice has the same effect as running it once.

| Step | Run it twice? |
|---|---|
| Expire active links whose time is over | Second run finds none (they're already `EXPIRED`) |
| Delete bytes of closed links | Second run finds none (`gridFsId` already removed) |
| Delete orphans | Second run finds none |

**Why this matters:** if the server crashes **in the middle** of a cleanup run, nothing is broken. The next run just finishes the work.
No "half-done" state needs special handling.

> **Rule:** background jobs should be idempotent. They *will* be interrupted someday.

### `fixedDelay` vs `fixedRate` vs `cron`

| Option | Meaning | Overlap possible? |
|---|---|---|
| `fixedDelay = 10 min` (used here) | Wait 10 min **after a run ends** | No |
| `fixedRate = 10 min` | Start every 10 min, by the clock | Yes, if a run takes longer than 10 min |
| `cron = "0 */10 * * * *"` | At fixed clock times | Yes |

`fixedDelay` was chosen so two cleanup runs can never overlap **inside one backend instance**.

---

## 6. Cleanup is for space, not for correctness

Important: **nothing depends on the cleanup job being on time.**
- An expired link can't be downloaded even if cleanup is late: the download query checks `expiresAt > now` itself.
- `info` checks `isOpenAt(now)` itself.

If cleanup stopped completely, users would still see correct behavior. Only disk space would stop being freed.
**Correctness must not depend on a timer.** That's a sign of a good design.

---

## 7. Known limits (advanced, and great for interviews)

No system handles every failure. Knowing your system's limits is what interviewers look for.

| Limit | What happens | Fix you could build |
|---|---|---|
| **Crash during `gridFs.store`** (after `reserve`) | GridFS writes chunks first and the `fs.files` entry last. A crash mid-way leaves chunks with **no** `fs.files` entry. The orphan check looks only at `fs.files`, so it never sees them, and the reserved space is never released. The counter drifts up. | A **reconciliation** job: every hour, recompute `usedBytes` = sum of `fs.files.length`, and delete chunks whose `files_id` has no `fs.files` entry |
| **Delete while someone is downloading** | `delete` frees the bytes immediately, so a download in progress can break halfway | Mark `DELETED` now, let cleanup delete the bytes later (as the last-download path already does) |
| **2+ backend instances** | Each runs its own `CleanupJob`. Still safe (all steps are atomic and idempotent), but work is duplicated | A distributed lock (e.g. ShedLock), or run cleanup in one separate worker |
| **Orphan scan loads a list** | `.into(new ArrayList<>())` holds every old file in memory. Fine for hundreds, slow for millions | Iterate with a cursor, in batches |
| **`release` after a crash** | If the process dies between `gridFs.delete` and `quota.release`, the space isn't released | The same reconciliation job fixes it |

---

## Break it

1. **See the rollback.** In `insertWithNewCode`, add `throw new RuntimeException("test");` as the first line. Restart.
   Check `db.storage.find()` and `db.fs.files.countDocuments()`. Upload in Postman (you get a 500). Check both again: unchanged. The rollback worked.
   Now **comment out the `catch` body** (keep `throw e;`), upload again, and check: the counter went up and a file is stuck in GridFS. Undo everything.
2. **Make an orphan by hand.** With the backend stopped, run in mongosh: `db.fs.files.find().limit(1)`, note the `_id`, then
   `db.shares.updateOne({ gridFsId: ObjectId("…") }, { $unset: { gridFsId: "" } })`. Now nothing points to that file.
   To avoid waiting an hour, start the backend with `"-Dspring-boot.run.arguments=--app.orphan-age=PT1S"` (see [08](08-testing-with-postman.md)).
   Watch the log 30 s later: `… 1 orphan files deleted`.

---

## Checkpoint

1. What is a compensating action? Give the example from `upload`.
2. Why does the `catch` block re-throw the exception?
3. The server loses power right after storing the bytes. What's left behind, and what fixes it?
4. Why does the orphan check ignore files younger than 1 hour?
5. Why is the link document inserted **last**?
6. What does idempotent mean, and why must the cleanup job be idempotent?
7. If the cleanup job stopped forever, would users see wrong behavior? Why not?
8. Name one failure this project does **not** fully handle, and how you'd fix it.

<details>
<summary>Answers</summary>

1. Doing the opposite of a step that already succeeded, because there's no automatic rollback. In `upload`: delete the stored bytes and release the reserved space.
2. The cleanup fixed the data, but the request still failed. The user (and the error handler) must still be told.
3. Bytes in GridFS with no link (an orphan), plus reserved space. The cleanup job's orphan step deletes them after 1 hour and releases the space.
4. An upload in progress also has bytes without a link for a moment. The age limit stops cleanup from deleting it.
5. A leftover without a link (an orphan) is harmless and repairable. A link without bytes is a broken promise to a user. So the visible thing is written last.
6. Running it twice has the same effect as once. Jobs get interrupted; an idempotent job just finishes the work on the next run.
7. No. Download and info check the time and limits themselves. Only disk space would stop being freed.
8. For example: a crash during `gridFs.store` leaves chunks the orphan check can't see, so the counter drifts. Fix: a reconciliation job that recomputes `usedBytes` and removes stray chunks.

</details>

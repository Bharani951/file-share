package com.example.fileshare.share;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.example.fileshare.config.AppProperties;
import com.mongodb.client.gridfs.model.GridFSFile;
import com.mongodb.client.result.UpdateResult;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** All the rules about shared files. Knows nothing about HTTP status codes. */
@Service
public class ShareService {

    private static final int MAX_CODE_ATTEMPTS = 5;

    /** What upload() gives back: the saved share + the delete code (in plain text, only this once). */
    public record Uploaded(Share share, String deleteCode) {}

    /** What download() gives back: the share (after counting) + the bytes to stream. */
    public record Download(Share share, GridFsResource content) {}

    /** What one cleanup run did. */
    public record CleanupReport(long expired, int filesDeleted, int orphansDeleted) {
        public boolean didSomething() {
            return expired > 0 || filesDeleted > 0 || orphansDeleted > 0;
        }
    }

    private final ShareRepository repository;
    private final MongoTemplate mongo;
    private final GridFsTemplate gridFs;
    private final FileTypeChecker typeChecker;
    private final StorageQuota quota;
    private final CodeGenerator codes;
    private final DeleteCodes deleteCodes;
    private final Clock clock;
    private final AppProperties app;

    public ShareService(ShareRepository repository, MongoTemplate mongo, GridFsTemplate gridFs,
                        FileTypeChecker typeChecker, StorageQuota quota, CodeGenerator codes,
                        DeleteCodes deleteCodes, Clock clock, AppProperties app) {
        this.repository = repository;
        this.mongo = mongo;
        this.gridFs = gridFs;
        this.typeChecker = typeChecker;
        this.quota = quota;
        this.codes = codes;
        this.deleteCodes = deleteCodes;
        this.clock = clock;
        this.app = app;
    }

    // ---------- Upload ----------

    public Uploaded upload(MultipartFile file, String expiryValue, String limitValue) throws IOException {
        // 1. Check everything that costs nothing first.
        ExpiryOption expiry = ExpiryOption.parse(expiryValue);
        Integer maxDownloads = DownloadLimit.parse(limitValue);
        if (file == null || file.isEmpty()) {
            throw new BadUploadException("Choose a file to upload. Empty files can't be shared.");
        }
        long size = file.getSize();
        if (size > app.maxFileSize().toBytes()) {
            throw new FileTooLargeException("The limit is " + app.maxFileSize().toMegabytes() + " MB per file.");
        }
        String name = FileNames.clean(file.getOriginalFilename());

        // 2. Read the real content. Throws FileRejectedException for a disguised file.
        String contentType = typeChecker.check(file, name);

        // 3. Reserve space BEFORE storing, so two uploads can't both squeeze past the limit.
        quota.reserve(size);

        ObjectId fileId = null;
        try {
            // 4. Stream the bytes into GridFS (never the whole file in memory).
            try (InputStream in = file.getInputStream()) {
                fileId = gridFs.store(in, name, contentType);
            }

            // 5. Save the link details that point to those bytes.
            String deleteCode = deleteCodes.generate();
            Instant now = clock.instant();
            Share share = insertWithNewCode(name, size, contentType, fileId, deleteCodes.hash(deleteCode),
                    now, now.plus(expiry.duration()), maxDownloads);
            return new Uploaded(share, deleteCode);
        } catch (IOException | RuntimeException e) {
            // Something failed after reserving: undo, so no space and no bytes are lost.
            if (fileId != null) {
                gridFs.delete(query(where("_id").is(fileId)));
            }
            quota.release(size);
            throw e;
        }
    }

    private Share insertWithNewCode(String name, long size, String contentType, ObjectId fileId, String deleteCodeHash,
                                    Instant createdAt, Instant expiresAt, Integer maxDownloads) {
        for (int attempt = 1; attempt <= MAX_CODE_ATTEMPTS; attempt++) {
            try {
                return repository.insert(new Share(codes.next(), name, size, contentType, fileId, deleteCodeHash,
                        createdAt, expiresAt, maxDownloads));
            } catch (DuplicateKeyException e) {
                // Two links got the same random code (astronomically rare). Try a new one.
            }
        }
        throw new IllegalStateException("Could not create a unique code after " + MAX_CODE_ATTEMPTS + " attempts");
    }

    // ---------- File info (never changes anything) ----------

    public Share info(String code) {
        Share share = repository.findByCode(code).orElseThrow(() -> new ShareNotFoundException(code));
        if (!share.isOpenAt(clock.instant())) {
            throw new ShareGoneException(code);
        }
        return share;
    }

    // ---------- Download: count it in ONE atomic step, then stream ----------

    public Download download(String code) {
        Share current = repository.findByCode(code).orElseThrow(() -> new ShareNotFoundException(code));
        Instant now = clock.instant();

        // "Add 1 to downloadCount, but ONLY IF the link is active, not expired, and below its limit."
        // maxDownloads never changes after upload, so reading it first is safe: the CONDITION
        // and the +1 still happen together inside MongoDB.
        Criteria stillOpen = where("_id").is(current.getId())
                .and("status").is(ShareStatus.ACTIVE)
                .and("expiresAt").gt(now);
        if (current.getMaxDownloads() != null) {
            stillOpen = stillOpen.and("downloadCount").lt(current.getMaxDownloads());
        }
        Share claimed = mongo.findAndModify(
                query(stillOpen),
                new Update().inc("downloadCount", 1),
                FindAndModifyOptions.options().returnNew(true),
                Share.class);

        if (claimed == null) {
            throw new ShareGoneException(code); // someone else took the last download, or time ran out
        }

        if (claimed.getMaxDownloads() != null && claimed.getDownloadCount() >= claimed.getMaxDownloads()) {
            // That was the last download: close the link now. The cleanup job deletes the bytes
            // on its next run (not right now: this person is still downloading them).
            mongo.updateFirst(
                    query(where("_id").is(claimed.getId()).and("status").is(ShareStatus.ACTIVE)),
                    new Update().set("status", ShareStatus.EXPIRED).set("closedAt", now),
                    Share.class);
        }

        GridFSFile stored = gridFs.findOne(query(where("_id").is(claimed.getGridFsId())));
        if (stored == null) {
            throw new ShareGoneException(code);
        }
        return new Download(claimed, gridFs.getResource(stored));
    }

    // ---------- Early delete with the secret code ----------

    public void delete(String code, String deleteCode) {
        Share share = repository.findByCode(code).orElseThrow(() -> new ShareNotFoundException(code));
        if (!deleteCodes.matches(deleteCode, share.getDeleteCodeHash())) {
            throw new WrongDeleteCodeException();
        }
        Share closed = mongo.findAndModify(
                query(where("_id").is(share.getId()).and("status").is(ShareStatus.ACTIVE)),
                new Update().set("status", ShareStatus.DELETED).set("closedAt", clock.instant()),
                FindAndModifyOptions.options().returnNew(true),
                Share.class);
        if (closed == null) {
            throw new ShareGoneException(code); // already expired or deleted
        }
        removeBytes(closed);
    }

    // ---------- Cleanup (called every 10 minutes by CleanupJob) ----------

    public CleanupReport cleanup() {
        Instant now = clock.instant();

        // 1. Close every link whose time has run out. (Links whose downloads ran out were
        //    already closed at their last download.)
        UpdateResult expired = mongo.updateMulti(
                query(where("status").is(ShareStatus.ACTIVE).and("expiresAt").lte(now)),
                new Update().set("status", ShareStatus.EXPIRED).set("closedAt", now),
                Share.class);

        // 2. Delete the bytes of every closed link that still has them.
        int filesDeleted = 0;
        List<Share> closedWithBytes = mongo.find(
                query(where("status").ne(ShareStatus.ACTIVE).and("gridFsId").ne(null)), Share.class);
        for (Share share : closedWithBytes) {
            if (removeBytes(share)) {
                filesDeleted++;
            }
        }

        // 3. Orphans: stored bytes that no link points to. Only a crash in the middle of an
        //    upload or a cleanup leaves these behind. The age limit protects uploads in progress.
        int orphansDeleted = 0;
        Date cutoff = Date.from(now.minus(app.orphanAge()));
        List<GridFSFile> oldFiles = gridFs.find(query(where("uploadDate").lt(cutoff))).into(new ArrayList<>());
        for (GridFSFile file : oldFiles) {
            boolean referenced = mongo.exists(query(where("gridFsId").is(file.getObjectId())), Share.class);
            if (!referenced) {
                gridFs.delete(query(where("_id").is(file.getObjectId())));
                quota.release(file.getLength());
                orphansDeleted++;
            }
        }

        return new CleanupReport(expired.getModifiedCount(), filesDeleted, orphansDeleted);
    }

    /**
     * Deletes a closed link's bytes and gives the space back. Safe to call twice at the same time:
     * step 1 lets exactly one caller "win" the file id, so space is never given back twice.
     */
    private boolean removeBytes(Share share) {
        if (share.getGridFsId() == null) {
            return false;
        }
        // 1. Take the file id off the link, in one atomic step. Returns the document as it WAS.
        Share before = mongo.findAndModify(
                query(where("_id").is(share.getId()).and("gridFsId").is(share.getGridFsId())),
                new Update().unset("gridFsId"),
                Share.class);
        if (before == null) {
            return false; // someone else already removed it
        }
        // 2. Delete the bytes. 3. Give the space back.
        gridFs.delete(query(where("_id").is(before.getGridFsId())));
        quota.release(before.getSizeBytes());
        return true;
    }
}
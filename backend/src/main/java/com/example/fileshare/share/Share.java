package com.example.fileshare.share;

import java.time.Instant;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One shared file's details, stored as one document in the "shares" collection.
 * The file's bytes are NOT here: they live in GridFS, and gridFsId points to them.
 */
@Document("shares")
@CompoundIndex(name = "status_expiresAt", def = "{'status': 1, 'expiresAt': 1}") // the cleanup job's query
public class Share {

    /** Expired/deleted links are kept this long as "tombstones", so they answer 410 instead of 404. */
    static final int TOMBSTONE_SECONDS = 7 * 24 * 60 * 60;

    @Id
    private String id;

    @Indexed(unique = true) // MongoDB refuses two links with the same code
    private String code;

    private String originalName;
    private long sizeBytes;
    private String contentType;

    @Indexed // the orphan check asks "does any share point to this file?"
    private ObjectId gridFsId; // null once the bytes are deleted

    private String deleteCodeHash; // SHA-256 of the delete code, never the code itself
    private Instant createdAt;
    private Instant expiresAt;
    private Integer maxDownloads; // null = unlimited
    private int downloadCount;
    private ShareStatus status;

    @Indexed(expireAfterSeconds = TOMBSTONE_SECONDS) // TTL: MongoDB deletes the document 7 days after this
    private Instant closedAt; // null while ACTIVE

    protected Share() {
        // Spring Data uses this when it reads a document back from MongoDB
    }

    public Share(String code, String originalName, long sizeBytes, String contentType, ObjectId gridFsId,
                 String deleteCodeHash, Instant createdAt, Instant expiresAt, Integer maxDownloads) {
        this.code = code;
        this.originalName = originalName;
        this.sizeBytes = sizeBytes;
        this.contentType = contentType;
        this.gridFsId = gridFsId;
        this.deleteCodeHash = deleteCodeHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.maxDownloads = maxDownloads;
        this.downloadCount = 0;
        this.status = ShareStatus.ACTIVE;
    }

    public String getId() { return id; }
    public String getCode() { return code; }
    public String getOriginalName() { return originalName; }
    public long getSizeBytes() { return sizeBytes; }
    public String getContentType() { return contentType; }
    public ObjectId getGridFsId() { return gridFsId; }
    public String getDeleteCodeHash() { return deleteCodeHash; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Integer getMaxDownloads() { return maxDownloads; }
    public int getDownloadCount() { return downloadCount; }
    public ShareStatus getStatus() { return status; }
    public Instant getClosedAt() { return closedAt; }

    /** null = unlimited. */
    public Integer downloadsLeft() {
        return maxDownloads == null ? null : Math.max(0, maxDownloads - downloadCount);
    }

    /** True if the link still works at this moment: active, time left, and a download left. */
    public boolean isOpenAt(Instant moment) {
        return status == ShareStatus.ACTIVE
                && expiresAt.isAfter(moment)
                && (maxDownloads == null || downloadCount < maxDownloads);
    }
}
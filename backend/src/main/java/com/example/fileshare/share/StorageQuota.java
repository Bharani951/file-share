package com.example.fileshare.share;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.example.fileshare.config.AppProperties;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Keeps total stored bytes under app.total-storage, using ONE counter document:
 *   { _id: "usage", usedBytes: 212000000 }   in the "storage" collection.
 *
 * Why not "add up all file sizes, then compare"? Two uploads at the same moment could both
 * see "350 MB used, mine fits" and together go over 400 MB. Same race as P02's clicks,
 * same cure: let MongoDB check AND add in one step.
 */
@Component
public class StorageQuota {

    static final String COLLECTION = "storage";
    private static final String ID = "usage";

    private final MongoTemplate mongo;
    private final long limitBytes;

    public StorageQuota(MongoTemplate mongo, AppProperties app) {
        this.mongo = mongo;
        this.limitBytes = app.totalStorage().toBytes();
    }

    /** Reserves space for a file, or throws StorageFullException. */
    public void reserve(long bytes) {
        // Make sure the counter document exists ($setOnInsert does nothing if it already does).
        mongo.upsert(query(where("_id").is(ID)), new Update().setOnInsert("usedBytes", 0L), COLLECTION);

        // "Add the bytes, but ONLY IF usedBytes + bytes <= limit", as one atomic operation.
        Document updated = mongo.findAndModify(
                query(where("_id").is(ID).and("usedBytes").lte(limitBytes - bytes)),
                new Update().inc("usedBytes", bytes),
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                COLLECTION);

        if (updated == null) {
            throw new StorageFullException(); // the condition didn't match: it wouldn't fit
        }
    }

    /** Gives space back (failed upload, deleted file). */
    public void release(long bytes) {
        mongo.updateFirst(query(where("_id").is(ID)), new Update().inc("usedBytes", -bytes), COLLECTION);
    }

    public long usedBytes() {
        Document usage = mongo.findById(ID, Document.class, COLLECTION);
        return usage == null ? 0 : ((Number) usage.get("usedBytes")).longValue();
    }
}
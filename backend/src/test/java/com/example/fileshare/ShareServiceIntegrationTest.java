package com.example.fileshare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.fileshare.share.Share;
import com.example.fileshare.share.ShareGoneException;
import com.example.fileshare.share.ShareRepository;
import com.example.fileshare.share.ShareService;
import com.example.fileshare.share.ShareStatus;
import com.example.fileshare.share.StorageFullException;
import com.example.fileshare.share.StorageQuota;
import com.example.fileshare.share.WrongDeleteCodeException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.mock.web.MockMultipartFile;

/**
 * The whole app against a real, throwaway MongoDB in Docker.
 * Storage is set to 20 KB here so "storage full" is easy to reach.
 * The cleanup job's first run is pushed 1 hour away, so it never runs in the middle of a test.
 */
@SpringBootTest(properties = {"app.total-storage=20KB", "app.cleanup-initial-delay=PT1H"})
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class})
class ShareServiceIntegrationTest {

    @Autowired ShareService shares;
    @Autowired ShareRepository repository;
    @Autowired GridFsTemplate gridFs;
    @Autowired StorageQuota quota;
    @Autowired MongoTemplate mongo;
    @Autowired MutableClock clock;

    @BeforeEach
    void startClean() {
        repository.deleteAll();
        gridFs.delete(new Query()); // every stored file
        mongo.dropCollection("storage"); // the usage counter starts again at 0
        clock.setTo(Instant.now());
    }

    @Test
    void anUploadedFileDownloadsByteForByte() throws Exception {
        MockMultipartFile file = textFile("notes.txt", 1000);

        ShareService.Uploaded uploaded = shares.upload(file, "1d", "5");
        ShareService.Download download = shares.download(uploaded.share().getCode());

        try (InputStream in = download.content().getInputStream()) {
            assertThat(in.readAllBytes()).isEqualTo(file.getBytes());
        }
        assertThat(shares.info(uploaded.share().getCode()).downloadsLeft()).isEqualTo(4);
        assertThat(quota.usedBytes()).isEqualTo(1000);
    }

    @Test
    void theLastDownloadGoesToExactlyOnePerson() throws Exception {
        String code = shares.upload(textFile("notes.txt", 100), "1d", "1").share().getCode();
        int people = 20;
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);

        List<Future<?>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(people)) {
            for (int i = 0; i < people; i++) {
                results.add(pool.submit(() -> {
                    go.await(); // everyone waits here, then all click at the same moment
                    try {
                        shares.download(code);
                        succeeded.incrementAndGet();
                    } catch (ShareGoneException e) {
                        refused.incrementAndGet();
                    }
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> result : results) {
                result.get(); // re-throws if anything unexpected happened
            }
        }

        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(refused.get()).isEqualTo(people - 1);
    }

    @Test
    void theLinkStopsWorkingWhenItsTimeRunsOut() throws Exception {
        String code = shares.upload(textFile("notes.txt", 100), "1h", "unlimited").share().getCode();

        clock.advance(Duration.ofMinutes(59));
        assertThat(shares.info(code).getCode()).isEqualTo(code); // 1 minute left: still works

        clock.advance(Duration.ofMinutes(2));
        assertThatThrownBy(() -> shares.info(code)).isInstanceOf(ShareGoneException.class);
        assertThatThrownBy(() -> shares.download(code)).isInstanceOf(ShareGoneException.class);
    }

    @Test
    void deletingNeedsTheRightCodeAndFreesTheSpace() throws Exception {
        ShareService.Uploaded uploaded = shares.upload(textFile("notes.txt", 500), "1d", "5");
        String code = uploaded.share().getCode();

        assertThatThrownBy(() -> shares.delete(code, "AAAA-BBBB-CCCC"))
                .isInstanceOf(WrongDeleteCodeException.class);
        assertThat(shares.info(code)).isNotNull(); // still there

        shares.delete(code, uploaded.deleteCode().toLowerCase()); // case doesn't matter

        assertThatThrownBy(() -> shares.info(code)).isInstanceOf(ShareGoneException.class);
        assertThat(gridFs.find(new Query())).isEmpty();
        assertThat(quota.usedBytes()).isZero();
    }

    @Test
    void uploadsAreRefusedWhenStorageIsFull() throws Exception {
        shares.upload(textFile("a.txt", 15 * 1024), "1d", "5");

        assertThatThrownBy(() -> shares.upload(textFile("b.txt", 10 * 1024), "1d", "5"))
                .isInstanceOf(StorageFullException.class);

        assertThat(quota.usedBytes()).isEqualTo(15 * 1024); // the refused upload reserved nothing
        assertThat(gridFs.find(new Query()).into(new ArrayList<>())).hasSize(1);
    }

    @Test
    void cleanupDeletesExpiredFilesButKeepsATombstone() throws Exception {
        String code = shares.upload(textFile("notes.txt", 2000), "1h", "5").share().getCode();
        clock.advance(Duration.ofHours(2));

        ShareService.CleanupReport report = shares.cleanup();

        assertThat(report.expired()).isEqualTo(1);
        assertThat(report.filesDeleted()).isEqualTo(1);
        assertThat(gridFs.find(new Query())).isEmpty();
        assertThat(quota.usedBytes()).isZero();

        Share tombstone = repository.findByCode(code).orElseThrow();
        assertThat(tombstone.getStatus()).isEqualTo(ShareStatus.EXPIRED);
        assertThat(tombstone.getClosedAt()).isNotNull(); // the TTL index removes it after 7 days
        assertThatThrownBy(() -> shares.info(code)).isInstanceOf(ShareGoneException.class); // 410, not 404
    }

    @Test
    void cleanupRemovesOrphanFiles() throws Exception {
        // Pretend the app crashed mid-upload: space reserved, bytes stored, but no share saved.
        quota.reserve(300);
        gridFs.store(new ByteArrayInputStream(new byte[300]), "lost.txt", "text/plain");
        clock.advance(Duration.ofHours(2)); // older than app.orphan-age (1 hour)

        ShareService.CleanupReport report = shares.cleanup();

        assertThat(report.orphansDeleted()).isEqualTo(1);
        assertThat(gridFs.find(new Query())).isEmpty();
        assertThat(quota.usedBytes()).isZero();
    }

    private static MockMultipartFile textFile(String name, int bytes) {
        return new MockMultipartFile("file", name, "text/plain", "x".repeat(bytes).getBytes(StandardCharsets.UTF_8));
    }
}
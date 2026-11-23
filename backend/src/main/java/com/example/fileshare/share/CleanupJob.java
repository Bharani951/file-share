package com.example.fileshare.share;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs ShareService.cleanup() on a timer, with no HTTP request behind it.
 * fixedDelay = wait this long AFTER a run finishes before starting the next one,
 * so two runs can never overlap.
 */
@Component
public class CleanupJob {

    private static final Logger log = LoggerFactory.getLogger(CleanupJob.class);

    private final ShareService shares;

    public CleanupJob(ShareService shares) {
        this.shares = shares;
    }

    @Scheduled(initialDelayString = "${app.cleanup-initial-delay}", fixedDelayString = "${app.cleanup-interval}")
    public void run() {
        ShareService.CleanupReport report = shares.cleanup();
        if (report.didSomething()) {
            log.info("Cleanup: {} links expired, {} files deleted, {} orphan files deleted",
                    report.expired(), report.filesDeleted(), report.orphansDeleted());
        }
    }
}
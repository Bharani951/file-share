package com.example.fileshare.share.dto;

import com.example.fileshare.share.Share;
import java.time.Duration;
import java.time.Instant;

/** GET /api/files/{code} → 200. No ids, no hashes: only what the download page shows. */
public record ShareInfoResponse(
        String name,
        long size,
        String type,
        Instant createdAt,
        Instant expiresAt,
        long secondsLeft, // computed by the SERVER, so a wrong clock in the browser can't matter
        Integer maxDownloads,
        Integer downloadsLeft) {

    public static ShareInfoResponse from(Share share, Instant now) {
        return new ShareInfoResponse(
                share.getOriginalName(),
                share.getSizeBytes(),
                share.getContentType(),
                share.getCreatedAt(),
                share.getExpiresAt(),
                Math.max(0, Duration.between(now, share.getExpiresAt()).toSeconds()),
                share.getMaxDownloads(),
                share.downloadsLeft());
    }
}
package com.example.fileshare.share.dto;

import com.example.fileshare.share.Share;
import java.time.Instant;

/** POST /api/files → 201. The ONLY response that ever contains the delete code. */
public record UploadResponse(
        String code,
        String url,
        String deleteCode,
        String name,
        long size,
        String type,
        Instant expiresAt,
        Integer maxDownloads) {

    public static UploadResponse from(Share share, String deleteCode, String frontendOrigin) {
        return new UploadResponse(
                share.getCode(),
                frontendOrigin + "/f/" + share.getCode(), // the download PAGE (frontend), not the raw bytes
                deleteCode,
                share.getOriginalName(),
                share.getSizeBytes(),
                share.getContentType(),
                share.getExpiresAt(),
                share.getMaxDownloads());
    }
}
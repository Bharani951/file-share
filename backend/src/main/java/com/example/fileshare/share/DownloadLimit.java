package com.example.fileshare.share;

/** The form sends "1", "5" or "unlimited". Unlimited becomes null. */
public final class DownloadLimit {

    private DownloadLimit() {
    }

    public static Integer parse(String value) {
        return switch (value == null ? "" : value) {
            case "1" -> 1;
            case "5" -> 5;
            case "unlimited" -> null;
            default -> throw new BadUploadException("maxDownloads must be 1, 5 or unlimited");
        };
    }
}
package com.example.fileshare.share;

import java.time.Duration;

/** The three expiry choices the website offers. The form sends "1h", "1d" or "7d". */
public enum ExpiryOption {
    ONE_HOUR("1h", Duration.ofHours(1)),
    ONE_DAY("1d", Duration.ofDays(1)),
    SEVEN_DAYS("7d", Duration.ofDays(7));

    private final String value;
    private final Duration duration;

    ExpiryOption(String value, Duration duration) {
        this.value = value;
        this.duration = duration;
    }

    public Duration duration() {
        return duration;
    }

    public static ExpiryOption parse(String value) {
        for (ExpiryOption option : values()) {
            if (option.value.equals(value)) {
                return option;
            }
        }
        throw new BadUploadException("expiry must be 1h, 1d or 7d");
    }
}
package com.example.fileshare.share;

/** A form field is missing or has a value we don't offer (e.g. expiry=3d). → 400 */
public class BadUploadException extends RuntimeException {

    public BadUploadException(String message) {
        super(message);
    }
}
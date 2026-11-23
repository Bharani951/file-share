package com.example.fileshare.share;

/** Storing this file would go over app.total-storage. → 507 Insufficient Storage */
public class StorageFullException extends RuntimeException {

    public StorageFullException() {
        super("Try again later, when older files have expired and been cleaned up.");
    }
}
package com.example.fileshare.share;

/** No link with this code exists (or its tombstone is already gone). → 404 */
public class ShareNotFoundException extends RuntimeException {

    public ShareNotFoundException(String code) {
        super("No file with code '" + code + "'");
    }
}